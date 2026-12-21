@file:Suppress("TooManyFunctions")

package se.uulm.snowballr.backend.validation

import arrow.core.Either
import arrow.core.EitherNel
import arrow.core.Nel
import arrow.core.nonEmptyListOf
import arrow.core.raise.Raise
import arrow.core.raise.ensure
import com.google.protobuf.FieldMask
import com.google.protobuf.util.FieldMaskUtil
import se.uulm.snowballr.backend.model.BlankField
import se.uulm.snowballr.backend.model.CompositeIssue
import se.uulm.snowballr.backend.model.EnumUnspecified
import se.uulm.snowballr.backend.model.InvalidEmail
import se.uulm.snowballr.backend.model.InvalidEnumValue
import se.uulm.snowballr.backend.model.InvalidFieldMask
import se.uulm.snowballr.backend.model.InvalidId
import se.uulm.snowballr.backend.model.MultipleOccurrences
import se.uulm.snowballr.backend.model.OutOfRangeValue
import se.uulm.snowballr.backend.model.TooLongField
import se.uulm.snowballr.backend.model.ValidationIssue
import se.uulm.snowballr.backend.model.constraint.UserConstraints
import java.util.UUID

/**
 * Email regex.
 *
 * See: https://stackoverflow.com/questions/201323/how-can-i-validate-an-email-address-using-a-regular-expression/201378#201378
 */
@Suppress("MaxLineLength", "StringShouldBeRawString")
private val EMAIL_REGEX =
    Regex(
        "(?:[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*|\"(?:[\\x01-\\x08\\x0b\\x0c\\x0e-\\x1f\\x21\\x23-\\x5b\\x5d-\\x7f]|\\\\[\\x01-\\x09\\x0b\\x0c\\x0e-\\x7f])*\")@(?:(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]*[a-z0-9])?|\\[(?:(?:(2(5[0-5]|[0-4][0-9])|1[0-9][0-9]|[1-9]?[0-9]))\\.){3}(?:(2(5[0-5]|[0-4][0-9])|1[0-9][0-9]|[1-9]?[0-9])|[a-z0-9-]*[a-z0-9]:(?:[\\x01-\\x08\\x0b\\x0c\\x0e-\\x1f\\x21-\\x5a\\x53-\\x7f]|\\\\[\\x01-\\x09\\x0b\\x0c\\x0e-\\x7f])+)])",
    )

/**
 * Ensures that the given field value is not blank (i.e., it contains at least one non-whitespace character).
 * If the value is blank, a [BlankField] validation issue is raised.
 *
 * @param name The name of the field being validated.
 * @param value The value of the field to check for blankness.
 */
fun Raise<ValidationIssue>.ensureFieldNonBlank(name: String, value: String) =
    ensure(value.isNotBlank()) { BlankField(name) }

/**
 * Ensures that the given field value does not exceed the specified maximum length.
 * If the value exceeds the maximum length, a [TooLongField] validation issue is raised.
 *
 * @param name The name of the field being validated.
 * @param value The value of the field to check for its length.
 * @param maxLength The maximum allowed length for the field value.
 */
fun Raise<ValidationIssue>.ensureFieldLength(name: String, value: String, maxLength: Int) =
    ensure(value.length <= maxLength) { TooLongField(name, maxLength, value.length) }

/**
 * Ensures that the given text field value is valid.
 *
 * Validity is defined as follows:
 * - The field value must not be blank.
 * - The field value must not exceed the specified maximum length.
 *
 * @param name The name of the field being validated.
 * @param value The value of the field to check for validity.
 * @param maxLength The maximum allowed length for the field value.
 */
fun Raise<ValidationIssue>.ensureTextFieldValidity(name: String, value: String, maxLength: Int) {
    ensureFieldNonBlank(name, value)
    ensureFieldLength(name, value, maxLength)
}

/**
 * Ensures that the provided enum value is neither the `UNSPECIFIED` nor the `UNRECOGNIZED` value.
 * Otherwise, an [EnumUnspecified] validation issue is raised.
 *
 * It is assumed that all gRPC enums have an `UNSPECIFIED` value with ordinal 0. The `UNRECOGNIZED` value is generated
 * by protobuf for enum numbers the backend does not know.
 *
 * @param name The name of the enum field being validated.
 * @param value The enum value to check for being `UNSPECIFIED` or `UNRECOGNIZED`.
 */
fun Raise<ValidationIssue>.ensureEnumNotUnspecified(name: String, value: Enum<*>) =
    ensure(value.ordinal > 0 && value.name != UNRECOGNIZED_ENUM_NAME) { EnumUnspecified(name) }

private const val UNRECOGNIZED_ENUM_NAME = "UNRECOGNIZED"

/**
 * Ensures that the provided [id] of field [name] has a valid format.
 *
 * @param name The name of the field being validated.
 * @param id The ID to check for validity.
 */
fun Raise<ValidationIssue>.ensureIdValidity(name: String, id: String) =
    ensure(runCatching { UUID.fromString(id) }.isSuccess) { InvalidId(name, id) }

/**
 * Ensures that the provided list of [ids] has a valid format.
 *
 * @param name The name of the id list being validated.
 * @param ids The list of IDs to check for validity.
 */
fun Raise<ValidationIssue>.ensureIdListValidity(name: String, ids: List<String>) {
    ids.forEach { ensureIdValidity(name, it) }
}

/**
 * Ensures that the provided list of [ids] does not contain any ID more than once.
 * If it does, a [MultipleOccurrences] validation issue is raised.
 *
 * IDs are compared by their parsed [UUID], so spellings that differ only in casing are treated as the same ID.
 * Therefore, all [ids] must be valid UUIDs, i.e., [ensureIdListValidity] must be called beforehand.
 *
 * @param name The name of the id list being validated.
 * @param ids The list of IDs to check for duplicates.
 */
fun Raise<ValidationIssue>.ensureIdListDistinct(name: String, ids: List<String>) {
    val multipleOccurrences = ids
        .groupBy { id -> UUID.fromString(id).toString() }
        .filterValues { occurrences -> occurrences.size > 1 }
        .map { (id, occurrences) -> id to occurrences.size }

    ensure(multipleOccurrences.isEmpty()) { MultipleOccurrences(name, multipleOccurrences) }
}

/**
 * Ensures that the provided email has a valid format.
 * If the email does not match the [EMAIL_REGEX], an [InvalidEmail] validation issue is raised.
 *
 * @param email The email address to validate.
 */
fun Raise<ValidationIssue>.ensureEmailValidity(email: String) =
    ensure(EMAIL_REGEX.matches(email)) { InvalidEmail(email) }

/**
 * Ensures that the provided stage is positive or null.
 * If the stage is negative, an [OutOfRangeValue] validation issue is raised.
 *
 * @param stage The stage value to validate.
 */
fun Raise<ValidationIssue>.ensureStageValidity(stage: Long) =
    ensure(stage >= 0) { OutOfRangeValue("stage", stage, 0, Long.MAX_VALUE) }

/**
 * Ensures that the provided first name is valid.
 * It checks that the first name is not blank and does not exceed the maximum length defined by
 * [UserConstraints.FIRST_NAME_MAX_LENGTH].
 *
 * @param firstName The first name to validate.
 */
fun Raise<ValidationIssue>.ensureFirstNameValidity(firstName: String) =
    ensureTextFieldValidity("first_name", firstName, UserConstraints.FIRST_NAME_MAX_LENGTH)

/**
 * Ensures that the provided last name is valid.
 * It checks that the last name is not blank and does not exceed the maximum length defined by
 * [UserConstraints.LAST_NAME_MAX_LENGTH].
 *
 * @param lastName The last name to validate.
 */
fun Raise<ValidationIssue>.ensureLastNameValidity(lastName: String) =
    ensureTextFieldValidity("last_name", lastName, UserConstraints.LAST_NAME_MAX_LENGTH)

/**
 * Ensures that the provided field mask is not empty (except `allowEmpty` is true) and it only contains allowed paths.
 *
 * If the field mask is not valid, a [InvalidFieldMask] validation issue is raised.
 *
 * @param fieldMask The [FieldMask] to validate.
 * @param allowedPaths The paths that are allowed in the field mask.
 * @param allowEmpty Whether to allow an empty field mask. Defaults to false.
 */
fun Raise<ValidationIssue>.ensureFieldMaskIsValid(
    fieldMask: FieldMask,
    allowedPaths: List<String>,
    allowEmpty: Boolean = false,
) {
    val paths = FieldMaskUtil.normalize(fieldMask).pathsList

    ensure(allowEmpty || paths.isNotEmpty()) { InvalidFieldMask.createForBlankFieldMask() }

    val unknownPaths = paths.filterNot { it in allowedPaths }
    ensure(unknownPaths.isEmpty()) {
        InvalidFieldMask.createForContainsInvalidFields(unknownPaths)
    }
}

/**
 * Ensures that the given number field is within the specified range.
 *
 * If the value is outside the range, an [OutOfRangeValue] validation issue is raised.
 *
 * @param T The type of the number field. Must be a subtype of [Comparable].
 * @param name The name of the field being validated.
 * @param value The value of the field to check for validity.
 * @param min The minimum allowed value for the field.
 * @param max The maximum allowed value for the field.
 */
fun <T : Comparable<T>> Raise<ValidationIssue>.ensureNumberFieldInRange(name: String, value: T, min: T, max: T) {
    ensure(value in min..max) {
        OutOfRangeValue(name, value, min, max)
    }
}

inline fun <reified T : Enum<T>> Raise<ValidationIssue>.ensureValidEnumValue(value: String, name: String) {
    ensure(runCatching { enumValueOf<T>(value) }.isSuccess) { InvalidEnumValue(value, name) }
}

fun <T> Raise<Nel<ValidationIssue>>.validateElementList(
    fieldPath: String,
    elements: List<T>,
    validateFn: (T) -> EitherNel<ValidationIssue, Unit>,
    elementName: String,
    selectedFields: Set<String>,
) {
    if (!hasPathOrIsEmpty(selectedFields, fieldPath)) return

    val validations = elements.mapIndexed { i, element ->
        val result = validateFn(element)
        if (result is Either.Left) {
            val issues = result.value.toList()
            val compositeIssue = CompositeIssue("Issues of $elementName at index $i", issues)
            Either.Left(nonEmptyListOf(compositeIssue))
        } else {
            result
        }
    }
    val issues = validations.filterIsInstance<Either.Left<Nel<ValidationIssue>>>().map { it.value }
    issues.reduceOrNull { acc, nel -> acc + nel }?.let { raise(it) }
}

/**
 * Checks whether the given path is included in the selected fields or if no fields are selected.
 *
 * Either use this with a set of selected fields from a field mask, or an empty set to indicate that all fields are
 * selected, i.e., no field mask was provided.
 *
 * @param selectedFields The set of selected field paths.
 * @param path The specific field path to check.
 * @return `true` if the selected fields are empty or if the path is included in the selected fields; `false`
 * otherwise.
 */
fun hasPathOrIsEmpty(selectedFields: Set<String>, path: String) = selectedFields.isEmpty() || path in selectedFields
