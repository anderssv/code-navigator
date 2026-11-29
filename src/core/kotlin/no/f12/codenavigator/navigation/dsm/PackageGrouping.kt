package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.PackageName

/** `dsm-depth` for the package-level tasks that keep full package names (strength, balance). */
object PackageGrouping {

    /**
     * [dependencies] with each package cut to [depth] levels below [root] (full names kept), and edges that end up
     * inside one group dropped. Depth 0 or less leaves them as they are.
     */
    fun atDepth(dependencies: List<PackageDependency>, root: PackageName, depth: Int): List<PackageDependency> {
        if (depth <= 0) return dependencies
        return dependencies.map { it.copy(sourcePackage = group(it.sourcePackage, root, depth), targetPackage = group(it.targetPackage, root, depth)) }
            .filter { it.sourcePackage != it.targetPackage }
    }

    fun group(pkg: PackageName, root: PackageName, depth: Int): PackageName {
        if (depth <= 0) return pkg
        val relative = pkg.truncate(root, depth).value
        return when {
            root.value.isEmpty() || !pkg.value.startsWith(root.value) -> PackageName(relative)
            relative.isEmpty() -> root
            else -> PackageName("${root.value}.$relative")
        }
    }
}
