package no.f12.codenavigator.navigation.changedsince

/** A git ref given by the user, checked before it is passed to git. */
object GitRef {

    /**
     * Rejects a ref starting with `-`: git reads it as an option, and some options do harm (`--output=<file>` makes
     * `git diff` write that file). No branch, tag or commit name starts with `-`.
     */
    fun checked(ref: String): String {
        require(ref.isNotBlank()) { "The git ref is empty" }
        require(!ref.startsWith("-")) { "'$ref' is not a git ref: a ref can't start with '-' (git would read it as an option)" }
        return ref
    }
}
