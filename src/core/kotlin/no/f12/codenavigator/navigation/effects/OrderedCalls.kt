package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File

/**
 * One call in a method body, in instruction order. [lambdaBodies]: lambdas created for this call (it takes a function
 * parameter), as the methods holding their bodies. [invokesFunction]: a call of a function value (`block(x)`), where
 * a lambda passed into this method runs. [strings]: string constants loaded since the previous call.
 */
data class OrderedCall(
    val callee: MethodRef,
    val line: Int?,
    val lambdaBodies: List<MethodRef>,
    val strings: List<String>,
    val invokesFunction: Boolean,
    /** The callee's JVM descriptor: tells overloads of one name apart. */
    val descriptor: String = "",
)

/** Every project method's calls in the order they appear in its bytecode: what the call graph's sets don't keep. */
class OrderedCalls(
    private val byMethod: Map<MethodRef, List<OrderedCall>>,
    private val declared: Map<ClassName, Set<String>>,
    private val abstractTypes: Set<ClassName> = emptySet(),
    private val byDescriptor: Map<Pair<MethodRef, String>, List<OrderedCall>> = emptyMap(),
) {

    /** An interface or abstract class: a call on it runs an implementation. */
    fun isAbstract(cls: ClassName): Boolean = cls in abstractTypes

    fun methods(): Set<MethodRef> = byMethod.keys

    /** One overload when its [descriptor] is known, else the calls of all overloads of the name. */
    fun of(method: MethodRef, descriptor: String? = null): List<OrderedCall> =
        descriptor?.let { byDescriptor[method to it] } ?: byMethod[method].orEmpty()

    /** The method that runs a lambda of class [cls]: invokeSuspend for a suspend lambda, else invoke. */
    fun bodyOf(cls: ClassName): MethodRef? = declared[cls]?.let { methods ->
        listOf("invokeSuspend", "invoke").firstOrNull { it in methods }?.let { MethodRef(cls, it) }
    }

    companion object {
        private const val FUNCTION_PREFIX = "kotlin/jvm/functions/Function"

        fun scan(classDirectories: List<File>, project: Set<ClassName>): OrderedCalls {
            val raw = mutableMapOf<MethodRef, MutableList<Pair<OrderedCall, List<ClassName>>>>()
            val rawByDescriptor = mutableMapOf<Pair<MethodRef, String>, List<Pair<OrderedCall, List<ClassName>>>>()
            val declared = mutableMapOf<ClassName, MutableSet<String>>()
            val abstractTypes = mutableSetOf<ClassName>()
            for (dir in classDirectories.filter { it.isDirectory }) {
                dir.walkTopDown().filter { it.isFile && it.extension == "class" }.forEach { scanClass(it, raw, rawByDescriptor, declared, abstractTypes) }
            }
            // Lambda classes (`new Foo$bar$1`) become their body method once every class is known.
            val lookup = OrderedCalls(emptyMap(), declared)
            fun resolve(list: List<Pair<OrderedCall, List<ClassName>>>) =
                list.map { (call, types) -> if (types.isEmpty()) call else call.copy(lambdaBodies = call.lambdaBodies + types.mapNotNull(lookup::bodyOf)) }
            return OrderedCalls(raw.mapValues { resolve(it.value) }, declared, abstractTypes, rawByDescriptor.mapValues { resolve(it.value) })
        }

        private fun scanClass(
            file: File,
            raw: MutableMap<MethodRef, MutableList<Pair<OrderedCall, List<ClassName>>>>,
            rawByDescriptor: MutableMap<Pair<MethodRef, String>, List<Pair<OrderedCall, List<ClassName>>>>,
            declared: MutableMap<ClassName, MutableSet<String>>,
            abstractTypes: MutableSet<ClassName>,
        ) {
            val reader = runCatching { ClassReader(file.readBytes()) }.getOrNull() ?: return
            val owner = ClassName.fromInternal(reader.className)
            if (reader.access and (Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT) != 0) abstractTypes += owner
            reader.accept(object : ClassVisitor(Opcodes.ASM9) {
                override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                    declared.getOrPut(owner) { mutableSetOf() }.add(name)
                    val method = MethodRef(owner, name)
                    val calls = mutableListOf<Pair<OrderedCall, List<ClassName>>>()
                    rawByDescriptor[method to descriptor] = calls
                    val all = raw.getOrPut(method) { mutableListOf() }
                    return object : MethodVisitor(Opcodes.ASM9) {
                        private var line: Int? = null
                        /** Lambdas made so far and not yet passed on: body method and the interface it implements. */
                        private val lambdaMethods = mutableListOf<Pair<MethodRef, String>>()
                        private val lambdaTypes = mutableListOf<ClassName>()
                        private val strings = mutableListOf<String>()

                        override fun visitLineNumber(l: Int, start: Label) { line = l }

                        override fun visitLdcInsn(value: Any?) { if (value is String) strings += value }

                        override fun visitInvokeDynamicInsn(n: String?, d: String?, bsm: Handle?, vararg args: Any?) {
                            val implemented = d?.let { org.objectweb.asm.Type.getReturnType(it).descriptor } ?: return
                            args.filterIsInstance<Handle>().firstOrNull()?.let { lambdaMethods += MethodRef(ClassName.fromInternal(it.owner), it.name) to implemented }
                        }

                        override fun visitMethodInsn(opcode: Int, calleeOwner: String, calleeName: String, calleeDescriptor: String, isInterface: Boolean) {
                            val cls = ClassName.fromInternal(calleeOwner)
                            if (calleeName == "<init>" && cls.isSynthetic() && cls != owner) {
                                lambdaTypes += cls
                                return
                            }
                            // A lambda goes to the first call that takes its interface: a Kotlin function type or a Java
                            // functional interface (Supplier, Runnable) alike. Lambda classes: any call taking a function.
                            val params = org.objectweb.asm.Type.getArgumentTypes(calleeDescriptor).map { it.descriptor }.toSet()
                            val takesFunction = params.any { it.startsWith("Lkotlin/jvm/functions/Function") || it.startsWith("Lkotlin/coroutines/") }
                            val passed = lambdaMethods.filter { it.second in params }
                            val bodies = passed.map { it.first }
                            val types = if (takesFunction) lambdaTypes.toList() else emptyList()
                            val call = OrderedCall(
                                callee = MethodRef(cls, calleeName),
                                line = line,
                                lambdaBodies = bodies,
                                strings = strings.toList(),
                                invokesFunction = calleeOwner.startsWith(FUNCTION_PREFIX) && calleeName == "invoke",
                                descriptor = calleeDescriptor,
                            )
                            calls += call to types
                            all += call to types
                            lambdaMethods.removeAll(passed)
                            if (takesFunction) lambdaTypes.clear()
                            strings.clear()
                        }
                    }
                }
            }, ClassReader.SKIP_FRAMES)
        }
    }
}
