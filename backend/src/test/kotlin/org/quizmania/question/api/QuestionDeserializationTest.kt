package org.quizmania.question.api

import com.fasterxml.jackson.databind.exc.ValueInstantiationException
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.quizmania.api.common.Question
import org.quizmania.api.common.QuestionType

class QuestionDeserializationTest {
  private val objectMapper = jacksonObjectMapper()

  @ParameterizedTest
  @CsvSource("CHOICE,0", "CHOICE,2", "FREE_INPUT,0", "FREE_INPUT,2", "ESTIMATE,0", "ESTIMATE,2")
  fun rejectsInvalidAnswerCountsWhenLoadingQuestions(type: QuestionType, answerCount: Int) {
    val questionId = "invalid-${type.name.lowercase()}"
    val question = buildMap {
      put("id", questionId)
      put("type", type.name)
      put("phrase", "Question?")
      put("correctAnswers", List(answerCount) { it.toString() })
      if (type == QuestionType.CHOICE) put("answerOptions", listOf("0", "1"))
    }
    val json = objectMapper.writeValueAsString(listOf(question))

    assertThatThrownBy { objectMapper.readValue<List<Question>>(json) }
      .isInstanceOf(ValueInstantiationException::class.java)
      .rootCause()
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("correctAnswers")
  }
}
