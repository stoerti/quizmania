package org.quizmania.question.api

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo

enum class QuestionType(
    val minPlayers: Int,
    val buzzable: Boolean
) {
    CHOICE(1, true),
    MULTIPLE_CHOICE(1, false),
    FREE_INPUT(1, true),
    ESTIMATE(2, false),
    SORT(1, false),
    ROUND_ROBIN(2, false)
}

@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.EXISTING_PROPERTY,
    property = "type",
    visible = true,
)
@JsonSubTypes(
    JsonSubTypes.Type(value = ChoiceQuestion::class, name = "CHOICE"),
    JsonSubTypes.Type(value = MultipleChoiceQuestion::class, name = "MULTIPLE_CHOICE"),
    JsonSubTypes.Type(value = FreeInputQuestion::class, name = "FREE_INPUT"),
    JsonSubTypes.Type(value = EstimateQuestion::class, name = "ESTIMATE"),
    JsonSubTypes.Type(value = SortQuestion::class, name = "SORT"),
    JsonSubTypes.Type(value = RoundRobinQuestion::class, name = "ROUND_ROBIN")
)
interface Question {
    val type: QuestionType
    val id: QuestionId
    val phrase: String
    val imagePath: String?
    val answerImagePath: String?
    val correctAnswers: List<String>
}

sealed class AbstractQuestion(
    override val type: QuestionType
) : Question

data class ChoiceQuestion(
  override val id: QuestionId,
  override val phrase: String,
  override val imagePath: String? = null,
  override val answerImagePath: String? = null,
  override val correctAnswers: List<String>,
  val answerOptions: List<String>
) : AbstractQuestion(QuestionType.CHOICE) {
  init {
    requireSingleCorrectAnswer(id, correctAnswers)
  }
}

data class MultipleChoiceQuestion(
  override val id: QuestionId,
  override val phrase: String,
  override val imagePath: String? = null,
  override val answerImagePath: String? = null,
  override val correctAnswers: List<String>,
  val answerOptions: List<String>
) : AbstractQuestion(QuestionType.MULTIPLE_CHOICE)

data class FreeInputQuestion(
  override val id: QuestionId,
  override val phrase: String,
  override val imagePath: String? = null,
  override val answerImagePath: String? = null,
  override val correctAnswers: List<String>,
) : AbstractQuestion(QuestionType.FREE_INPUT) {
  init {
    requireSingleCorrectAnswer(id, correctAnswers)
  }
}

data class EstimateQuestion(
  override val id: QuestionId,
  override val phrase: String,
  override val imagePath: String? = null,
  override val answerImagePath: String? = null,
  override val correctAnswers: List<String>,
) : AbstractQuestion(QuestionType.ESTIMATE) {
  init {
    requireSingleCorrectAnswer(id, correctAnswers)
  }
}

data class SortQuestion(
  override val id: QuestionId,
  override val phrase: String,
  override val imagePath: String? = null,
  override val answerImagePath: String? = null,
  override val correctAnswers: List<String>,
  val answerOptions: List<String>
) : AbstractQuestion(QuestionType.SORT)

data class RoundRobinQuestion(
  override val id: QuestionId,
  override val phrase: String,
  override val imagePath: String? = null,
  override val answerImagePath: String? = null,
  override val correctAnswers: List<String>,
) : AbstractQuestion(QuestionType.ROUND_ROBIN)

private fun requireSingleCorrectAnswer(id: QuestionId, correctAnswers: List<String>) {
  require(correctAnswers.size == 1) {
    "Question '$id' must have exactly one correct answer, found ${correctAnswers.size}"
  }
}
