package no.f12.codenavigator.navigation.refactor

/**
 * Checks the shape of move arguments before any source is parsed. Telling a package from a class goes by Kotlin's
 * naming convention (classes start with an upper-case letter); a mix-up otherwise rewrites the wrong names everywhere.
 */
internal object MoveTargets {

    fun requireClass(param: String, fqcn: String, from: String? = null) {
        require('.' in fqcn) { "'$param' needs the class with its package, e.g. com.example.Foo, not '$fqcn'." }
        val simple = fqcn.substringAfterLast('.')
        require(simple.first().isUpperCase()) {
            val suggestion = from?.substringAfterLast('.')?.let { " Did you mean $fqcn.$it?" } ?: ""
            "'$param' is a class (package + class name), but '$fqcn' looks like a package.$suggestion"
        }
    }

    fun requirePackage(param: String, pkg: String) {
        val last = pkg.substringAfterLast('.')
        require(last.isNotEmpty() && !last.first().isUpperCase()) {
            "'$param' is a package, but '$pkg' looks like a class. Did you mean ${pkg.substringBeforeLast('.')}?"
        }
    }
}
