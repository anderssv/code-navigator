package no.f12.codenavigator.navigation.bytecode

import org.objectweb.asm.Opcodes

object KotlinMethodFilter {

    private val EXCLUDED_METHODS = setOf(
        "<init>", "<clinit>",
        "toString", "hashCode", "equals",
        "copy",
        "\$values", "valueOf", "values",
        "main",
    )

    private val DATA_CLASS_COMPONENT = Regex("""^component\d+$""")
    private val LAMBDA_METHOD = Regex("""\${'$'}lambda\${'$'}""")
    private val SYNTHETIC_PREFIX = "access$"
    private val VALUE_CLASS_SUFFIX = Regex("""^(box|unbox|equals|hashCode|toString|constructor)-impl\d*$""")
    private val MANGLED_COPY = Regex("""^copy-[A-Za-z0-9_-]+(\${'$'}default)?$""")
    private val DEFAULT_BRIDGE_SUFFIX = "\$default"
    private val FOR_INLINE_SUFFIX = "\$\$forInline"

    private val KOTLIN_ACCESSOR = Regex("""^(get|set|is)[A-Z]""")

    val EXCLUDED_FIELDS = setOf("INSTANCE")

    private val INITIALIZER_METHODS = setOf("<init>", "<clinit>")

    /**
     * [treatInitializersAsGenerated] is false when the method is in the caller role: a constructor or
     * static initializer holds real code — property initializers and `init {}` blocks, including those of
     * anonymous `object :` expressions (compiled into `Outer$fn$1.<init>`) — so a call made from one is a
     * real call site. As a callee (nothing user-written to show) it stays noise. The same goes for `main`: never
     * called from the project, but the calls made from it are real.
     */
    fun isGenerated(
        methodName: String,
        treatLambdaBodyAsGenerated: Boolean = true,
        treatInitializersAsGenerated: Boolean = true,
    ): Boolean {
        if (!treatInitializersAsGenerated && (methodName in INITIALIZER_METHODS || methodName == "main")) return false
        if (methodName in EXCLUDED_METHODS) return true
        if (methodName.startsWith(SYNTHETIC_PREFIX)) return true
        if (DATA_CLASS_COMPONENT.matches(methodName)) return true
        if (methodName.startsWith("copy$")) return true
        if (MANGLED_COPY.matches(methodName)) return true
        if (treatLambdaBodyAsGenerated && LAMBDA_METHOD.containsMatchIn(methodName)) return true
        if (VALUE_CLASS_SUFFIX.matches(methodName)) return true
        if (methodName.endsWith(DEFAULT_BRIDGE_SUFFIX)) return true
        if (methodName.endsWith(FOR_INLINE_SUFFIX)) return true
        return false
    }

    fun isExcludedMethod(name: String, access: Int): Boolean {
        if (isGenerated(name)) return true
        if (access and Opcodes.ACC_SYNTHETIC != 0) return true
        return false
    }

    fun isAccessorForField(methodName: String, fieldNames: Set<String>): Boolean {
        if (!KOTLIN_ACCESSOR.containsMatchIn(methodName)) return false

        val prefix = when {
            methodName.startsWith("get") -> "get"
            methodName.startsWith("set") -> "set"
            methodName.startsWith("is") -> "is"
            else -> return false
        }
        return propertyName(methodName.removePrefix(prefix)) in fieldNames
    }

    /** The JavaBeans rule an accessor's name came from: AppId -> appId, but URL -> URL, BUSINESS_ZONE -> BUSINESS_ZONE. */
    fun propertyName(afterPrefix: String): String =
        if (afterPrefix.length > 1 && !afterPrefix[1].isLowerCase()) afterPrefix else afterPrefix.replaceFirstChar { it.lowercase() }
}
