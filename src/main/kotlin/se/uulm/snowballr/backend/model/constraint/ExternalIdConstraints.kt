package se.uulm.snowballr.backend.model.constraint

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import se.uulm.snowballr.backend.model.dto.paper.ExternalId
import se.uulm.snowballr.backend.model.dto.paper.ExternalIdType
import kotlin.reflect.KClass

object ExternalIdConstraints {
    const val EXTERNAL_ID_MAX_LENGTH = 100

    /**
     * Matches a [DOI](https://www.doi.org/) of the form `10.<registrant code of 4 or more digits>/<suffix>`, e.g.
     * `10.1000/xyz123` or `10.48550/arXiv.2202.01037`.
     *
     * [Scheme](https://www.doi.org/the-identifier/what-is-a-doi/).
     */
    private val DOI_REGEX = Regex("""^10\.\d{4,}/\S+$""")

    /**
     * Matches the current [ArXiv](https://arxiv.org/) `YYMM.NNNNN` scheme introduced in 2007, e.g. `2101.00001`,
     * optionally with a `vN` version suffix, e.g. `2101.00001v2`.
     */
    private val ARXIV_NEW_STYLE_REGEX = Regex("""^\d{4}\.\d{4,5}(v\d+)?$""")

    /**
     * Matches the legacy [ArXiv](https://arxiv.org/) `archive.subject-class/YYMMNNN` scheme used before the
     * `YYMM.NNNNN` scheme was introduced in 2007, e.g. `hep-th/9901001`.
     *
     * An ArXiv identifier matches either this or the [ARXIV_NEW_STYLE_REGEX] scheme.
     * [Scheme](https://info.arxiv.org/help/arxiv_identifier.html).
     */
    private val ARXIV_OLD_STYLE_REGEX = Regex("""^[a-z-]+(\.[A-Z]{2})?/\d{7}(v\d+)?$""")

    /**
     * Matches a numeric ID as used by
     * [Microsoft Academic Graph](https://www.microsoft.com/en-us/research/project/microsoft-academic-graph/) (MAG),
     * [PubMed](https://pubmed.ncbi.nlm.nih.gov/)/[Medline](https://www.nlm.nih.gov/medline/medline_home.html)
     * (PMID) and [IEEE Xplore](https://ieeexplore.ieee.org/) (article number), e.g. `12345678`.
     */
    private val DIGITS_ONLY_REGEX = Regex("""^\d+$""")

    /**
     * Matches a [PubMed Central](https://pmc.ncbi.nlm.nih.gov/) ID, i.e. the `PMC` prefix followed by digits, e.g.
     * `PMC1234567`.
     */
    private val PUB_MED_CENTRAL_REGEX = Regex("""^PMC\d+$""")

    /**
     * Matches a [Semantic Scholar](https://www.semanticscholar.org/) paper ID, a 40 character lowercase hex string.
     */
    private val SEMANTIC_SCHOLAR_REGEX = Regex("""^[a-f0-9]{40}$""")

    /**
     * Matches the short form of an [OpenAlex](https://openalex.org/) work ID, i.e. the `W` prefix followed by digits,
     * e.g. `W2741809807`. The prefix is matched case-insensitively, since OpenAlex IDs are case-insensitive, and is
     * uppercased during normalization (see [ExternalIdType.OPEN_ALEX]).
     */
    private val OPEN_ALEX_REGEX = Regex("""^[Ww]\d+$""")

    /**
     * Matches the current [ACL Anthology](https://aclanthology.org/) ID scheme introduced in 2020,
     * `YYYY.<venue>-<volume>.<paper>`, e.g. `2021.acl-long.1`.
     */
    private val ACL_NEW_STYLE_REGEX = Regex("""^\d{4}\.[a-z0-9]+-[a-z0-9]+\.\d+$""")

    /**
     * Matches the legacy [ACL Anthology](https://aclanthology.org/) ID scheme used before 2020,
     * `<collection letter><2 digit year>-<paper number>`, e.g. `P19-1007`.
     *
     * An ACL Anthology identifier matches either this or the [ACL_NEW_STYLE_REGEX] scheme.
     * [Scheme](https://aclanthology.org/info/ids/).
     */
    private val ACL_OLD_STYLE_REGEX = Regex("""^[A-Z]\d{2}-\d{3,4}$""")

    /**
     * Matches a [dblp](https://dblp.org/) record key of the form `<prefix>/<conference-or-journal>/<id-suffix>`,
     * e.g. `journals/tods/Bernstein83` or `journals/corr/abs-2103-05387`.
     *
     * [Scheme](https://dblp.org/xml/docu/dblpxml.pdf).
     */
    private val DBLP_REGEX = Regex("""^[a-z]+(/[A-Za-z0-9_-]+){2,}$""")

    /**
     * Whether the given [value] matches the format expected for the given [type].
     */
    fun matchesExpectedFormat(type: ExternalIdType, value: String): Boolean = when (type) {
        ExternalIdType.DOI -> DOI_REGEX.matches(value)
        ExternalIdType.ARXIV -> ARXIV_NEW_STYLE_REGEX.matches(value) || ARXIV_OLD_STYLE_REGEX.matches(value)
        ExternalIdType.MAG,
        ExternalIdType.PUB_MED,
        ExternalIdType.MEDLINE,
        ExternalIdType.IEEE_XPLORE,
        -> DIGITS_ONLY_REGEX.matches(value)
        ExternalIdType.PUB_MED_CENTRAL -> PUB_MED_CENTRAL_REGEX.matches(value)
        ExternalIdType.SEMANTIC_SCHOLAR -> SEMANTIC_SCHOLAR_REGEX.matches(value)
        ExternalIdType.ACL -> ACL_NEW_STYLE_REGEX.matches(value) || ACL_OLD_STYLE_REGEX.matches(value)
        ExternalIdType.DBLP -> DBLP_REGEX.matches(value)
        ExternalIdType.OPEN_ALEX -> OPEN_ALEX_REGEX.matches(value)
    }
}

@NotBlank
@Size(min = 1, max = ExternalIdConstraints.EXTERNAL_ID_MAX_LENGTH)
@Constraint(validatedBy = [])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class ExternalIdValue(
    val message: String = "",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

/**
 * The trimmed value of an [ExternalId] must match the format of its type, see
 * [ExternalIdConstraints.matchesExpectedFormat]. The violation is reported on the value.
 */
@Constraint(validatedBy = [ExternalIdFormatValidator::class])
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class ExternalIdFormat(
    val message: String = "does not match the format of the external ID type",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class ExternalIdFormatValidator : ConstraintValidator<ExternalIdFormat, ExternalId> {
    override fun isValid(value: ExternalId?, context: ConstraintValidatorContext): Boolean {
        if (value == null) return true // null is @NotNull's job, by convention
        // A blank or too long value is reported by @ExternalIdValue; like gRPC, its format is not checked then.
        if (value.value.isBlank() || value.value.length > ExternalIdConstraints.EXTERNAL_ID_MAX_LENGTH) return true
        if (ExternalIdConstraints.matchesExpectedFormat(value.type, value.value.trim())) return true

        context.disableDefaultConstraintViolation()
        context.buildConstraintViolationWithTemplate(context.defaultConstraintMessageTemplate)
            .addPropertyNode("value")
            .addConstraintViolation()
        return false
    }
}

/**
 * A list of [ExternalId]s may contain at most one external ID per type.
 */
@Constraint(validatedBy = [UniqueExternalIdTypesValidator::class])
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
annotation class UniqueExternalIdTypes(
    val message: String = "must contain at most one external ID per type",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class UniqueExternalIdTypesValidator : ConstraintValidator<UniqueExternalIdTypes, List<ExternalId>> {
    override fun isValid(value: List<ExternalId>?, context: ConstraintValidatorContext): Boolean {
        if (value == null) return true // null is @NotNull's job, by convention
        val duplicateTypes = value.groupingBy { it.type }.eachCount().filterValues { it > 1 }.keys
        if (duplicateTypes.isEmpty()) return true

        // The enum names contain no `{` or `$`, so they are safe in a message template.
        context.disableDefaultConstraintViolation()
        context.buildConstraintViolationWithTemplate(
            "must contain at most one external ID per type, but contains several of: ${duplicateTypes.joinToString()}",
        ).addConstraintViolation()
        return false
    }
}
