package org.quizmania.game.command.application.domain

import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.quizmania.game.*
import org.quizmania.api.common.GameQuestionMode
import org.quizmania.api.common.QuestionType
import org.quizmania.game.command.application.state.PlayerAnswer
import org.quizmania.api.common.EstimateQuestion
import org.quizmania.api.common.FreeInputQuestion
import org.quizmania.api.common.MultipleChoiceQuestion
import org.quizmania.api.common.SortQuestion
import java.util.*

class QuestionScoringPolicyTest {
  @Test
  fun multipleChoiceScoresEachCorrectSelectionRegardlessOfOrder() {
    val policy = QuestionScoringPolicy(
      MultipleChoiceQuestion(
        type = QuestionType.MULTIPLE_CHOICE,
        id = "primes",
        phrase = "Which numbers are prime?",
        correctAnswers = listOf("3", "7"),
        answerOptions = listOf("3", "7", "9", "42"),
      ),
      GameQuestionMode.COLLECTIVE,
      listOf(
        PlayerAnswer(PLAYER_ANSWER_1, GAME_PLAYER_1, "7, 3"),
        PlayerAnswer(PLAYER_ANSWER_2, GAME_PLAYER_2, "3, 9"),
        PlayerAnswer(PLAYER_ANSWER_3, GAME_PLAYER_3, "7"),
      ),
    )

    Assertions.assertThat(policy.resolvePoints()).containsExactlyInAnyOrderEntriesOf(mapOf(
      GAME_PLAYER_1 to 10,
      GAME_PLAYER_2 to 0,
      GAME_PLAYER_3 to 5,
    ))
  }

  @Test
  fun estimateQuestion() {
    val gameQuestion = QuestionScoringPolicy(
      EstimateQuestion(
        type = QuestionType.ESTIMATE,
        id = UUID.randomUUID().toString(),
        phrase = "Question?",
        correctAnswers = listOf("100")
      ),
      GameQuestionMode.COLLECTIVE,
      mutableListOf(
        PlayerAnswer(PLAYER_ANSWER_1, GAME_PLAYER_1, "90"),
        PlayerAnswer(PLAYER_ANSWER_2, GAME_PLAYER_2, "98"),
        PlayerAnswer(PLAYER_ANSWER_3, GAME_PLAYER_3, "103"),
      ),
    )

    val result = gameQuestion.resolvePoints()

      Assertions.assertThat(result).containsExactlyInAnyOrderEntriesOf(mapOf(
        GAME_PLAYER_1 to 5,
        GAME_PLAYER_2 to 20,
        GAME_PLAYER_3 to 10,
      ))
  }

  @Test
  fun sortQuestion() {
    val gameQuestion = QuestionScoringPolicy(
      SortQuestion(
        type = QuestionType.SORT,
        id = UUID.randomUUID().toString(),
        phrase = "Sort these items?",
        correctAnswers = listOf("A", "B", "C", "D"),
        answerOptions = listOf("A", "B", "C", "D")
      ),
      GameQuestionMode.COLLECTIVE,
      mutableListOf(
        PlayerAnswer(PLAYER_ANSWER_1, GAME_PLAYER_1, "A, B, C, D"), // Perfect - distance 0
        PlayerAnswer(PLAYER_ANSWER_2, GAME_PLAYER_2, "A, B, D, C"), // 1 swap - distance 1
        PlayerAnswer(PLAYER_ANSWER_3, GAME_PLAYER_3, "D, C, B, A"), // Completely reversed - distance 6
      ),
    )

    val result = gameQuestion.resolvePoints()

    // Linear scoring: max distance for 4 items is 6
    // Player 1: distance 0 -> 20 points + 5 bonus = 25 points (perfect)
    // Player 2: distance 1 -> (1 - 1/6) * 20 = 16.67 -> 16 points
    // Player 3: distance 6 -> (1 - 6/6) * 20 = 0 points
    Assertions.assertThat(result).containsExactlyInAnyOrderEntriesOf(mapOf(
      GAME_PLAYER_1 to 15,
      GAME_PLAYER_2 to 6,
      GAME_PLAYER_3 to 0,
    ))
  }

  @Test
  fun sortQuestion_withSixItems() {
    val gameQuestion = QuestionScoringPolicy(
      SortQuestion(
        type = QuestionType.SORT,
        id = UUID.randomUUID().toString(),
        phrase = "Sort these items?",
        correctAnswers = listOf("A", "B", "C", "D", "E", "F"),
        answerOptions = listOf("A", "B", "C", "D", "E", "F")
      ),
      GameQuestionMode.COLLECTIVE,
      mutableListOf(
        PlayerAnswer(PLAYER_ANSWER_1, GAME_PLAYER_1, "A, B, C, D, E, F"), // Perfect - distance 0
        PlayerAnswer(PLAYER_ANSWER_2, GAME_PLAYER_2, "A, B, C, D, F, E"), // 1 swap - distance 1
        PlayerAnswer(PLAYER_ANSWER_3, GAME_PLAYER_3, "F, E, C, D, A, B"), // Halfway reversed
        PlayerAnswer(PLAYER_ANSWER_4, GAME_PLAYER_4, "F, E, D, C, B, A"), // Completely reversed - distance 15
      ),
    )

    val result = gameQuestion.resolvePoints()

    // Linear scoring: max distance for 6 items is 15 (6*5/2)
    // Player 1: distance 0 -> 10 points + 5 bonus = 15 points (perfect)
    // Player 2: distance 1 -> (0.5 - 1/15) * 20 = 8.67 -> 8 points
    // Player 3: distance 15 -> (0.5 - 15/15) * 20 = 0 points
    Assertions.assertThat(result).containsExactlyInAnyOrderEntriesOf(mapOf(
      GAME_PLAYER_1 to 15,
      GAME_PLAYER_2 to 8,
      GAME_PLAYER_3 to 0,
      GAME_PLAYER_4 to 0,
    ))
  }

  @Test
  fun sortQuestion_calculateDistance() {
    val gameQuestion = QuestionScoringPolicy(
      SortQuestion(
        type = QuestionType.SORT,
        id = UUID.randomUUID().toString(),
        phrase = "Sort these items?",
        correctAnswers = listOf("A", "B", "C", "D"),
        answerOptions = listOf("A", "B", "C", "D")
      ),
      GameQuestionMode.COLLECTIVE,
      emptyList(),
    )

    // Test perfect order
    Assertions.assertThat(gameQuestion.calculateSortDistance(
      listOf("A", "B", "C", "D"),
      listOf("A", "B", "C", "D")
    )).isEqualTo(0)

    // Test one swap (C and D swapped)
    Assertions.assertThat(gameQuestion.calculateSortDistance(
      listOf("A", "B", "D", "C"),
      listOf("A", "B", "C", "D")
    )).isEqualTo(1)

    // Test completely reversed
    Assertions.assertThat(gameQuestion.calculateSortDistance(
      listOf("D", "C", "B", "A"),
      listOf("A", "B", "C", "D")
    )).isEqualTo(6)
  }

  @ParameterizedTest
  @CsvSource(
    "muenchen,München,true",
    "münchen,München,true",
    "MUENCHEN,München,true",
    "MUENCHEN,Nünchen,false",
    "Ironman,ironman,true",
    "Ironman,Iron Man,true",
    "Ironman,Ironman,true",
    "Ironman,Ironman!,true",
    "Ironman,Lronman,false",
  )
  fun createGame_ok(correctAnswer: String, playerAnswer: String, correct: Boolean) {
    val gameQuestion = QuestionScoringPolicy(
      FreeInputQuestion(
        type = QuestionType.FREE_INPUT,
        id = UUID.randomUUID().toString(),
        phrase = "Question?",
        correctAnswers = listOf(correctAnswer)
      ),
      GameQuestionMode.COLLECTIVE,
      mutableListOf(PlayerAnswer(PLAYER_ANSWER_1, GAME_PLAYER_1, playerAnswer)),
    )

    val result = gameQuestion.resolvePoints()

    if (correct) {
      Assertions.assertThat(result).containsExactlyInAnyOrderEntriesOf(mapOf(GAME_PLAYER_1 to 10))
    } else {
      Assertions.assertThat(result).isEmpty()
    }
  }

  @ParameterizedTest
  @CsvSource(
    "München,muenchen",
    "MUENCHEN,muenchen",
    "Iron man,ironman",
    "Ironman,ironman",
    "iRoNmAn,ironman",
    "iRoNmAn!,ironman",
    "iRoNmAn 2,ironman2",
    "Fuß,fuss",
  )
  fun cleanupAnswerString(source: String, target: String) {
    Assertions.assertThat(QuestionScoringPolicy.cleanupAnswerString(source)).isEqualTo(target)
  }
}
