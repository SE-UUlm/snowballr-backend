package se.uulm.snowballr.backend.model.constraint

object ProjectConstraints {
    const val NAME_MAX_LENGTH = 100

    // settings
    const val SIMILARITY_THRESHOLD_MIN_VALUE = 0.2f
    const val SIMILARITY_THRESHOLD_MAX_VALUE = 1.0f
    const val NUMBER_OF_REVIEWERS_MIN_VALUE = 1L
    const val NUMBER_OF_REVIEWERS_MAX_VALUE = 10L
}
