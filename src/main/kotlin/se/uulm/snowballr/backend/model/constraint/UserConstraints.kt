package se.uulm.snowballr.backend.model.constraint

object UserConstraints {
    const val FIRST_NAME_MAX_LENGTH = 100
    const val LAST_NAME_MAX_LENGTH = 100
    const val INVITATION_QUERY_MIN_LENGTH = 3

    // Password
    const val PASSWORD_MIN_NUMBER_LOWERCASE_LETTERS = 2
    const val PASSWORD_MIN_NUMBER_UPPERCASE_LETTERS = 2
    const val PASSWORD_MIN_NUMBER_DIGITS = 2
    const val PASSWORD_MIN_NUMBER_SPECIAL_CHARS = 2
    const val PASSWORD_MIN_LENGTH = 8
    val SPECIAL_CHAR_REGEX = Regex("[" + Regex.escape("#$%&@^`~.,:;\"'/|_-<>*+!?={[()]}ß") + "]")
}
