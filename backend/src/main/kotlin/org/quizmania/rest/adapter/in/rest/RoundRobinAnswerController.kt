package org.quizmania.rest.adapter.`in`.rest

import com.fasterxml.jackson.databind.ObjectMapper
import org.quizmania.game.api.GameId
import org.quizmania.game.api.GameQuestionId
import org.quizmania.question.api.QuestionType
import org.quizmania.question.api.RoundRobinQuestion
import org.quizmania.question.port.`in`.FindQuestionPort
import org.quizmania.rest.port.`in`.FindGamePort
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.CookieValue
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping(value = ["/api/game"], produces = [MediaType.APPLICATION_JSON_VALUE])
class RoundRobinAnswerController(
  private val games: FindGamePort,
  private val questions: FindQuestionPort,
  private val gameEvents: GameEventsController,
  private val objectMapper: ObjectMapper,
) {
  @GetMapping("/{gameId}/question/{gameQuestionId}/round-robin/answers")
  fun findAnswers(
    @PathVariable gameId: GameId,
    @PathVariable gameQuestionId: GameQuestionId,
    @CookieValue(name = "username", defaultValue = "someUser") username: String,
    @RequestParam(name = "q", defaultValue = "") query: String,
    @RequestParam(name = "limit", defaultValue = "20") limit: Int,
  ): ResponseEntity<List<RoundRobinAnswerDto>> {
    val game = games.findById(gameId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
    if (game.moderator != username) throw ResponseStatusException(HttpStatus.FORBIDDEN)

    val events = gameEvents.getGameEvents(gameId.toString(), 0).body.orEmpty()
    val questionAsked = events.asSequence()
      .filter { it.eventType == "QuestionAskedEvent" }
      .map { objectMapper.readTree(it.payload) }
      .singleOrNull { it.path("gameQuestionId").asText() == gameQuestionId.toString() }
      ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
    if (questionAsked.path("question").path("type").asText() != QuestionType.ROUND_ROBIN.name)
      throw ResponseStatusException(HttpStatus.BAD_REQUEST)

    val question = questions.getQuestion(questionAsked.path("question").path("id").asText()) as RoundRobinQuestion
    val usedAnswers = events.asSequence()
      .filter { it.eventType == "QuestionAnsweredEvent" }
      .map { objectMapper.readTree(it.payload) }
      .filter { it.path("gameQuestionId").asText() == gameQuestionId.toString() }
      .map { it.path("answer").asText() }
      .toSet()
    val normalizedQuery = query.trim()
    val answers = question.answerOptions.asSequence()
      .filter { normalizedQuery.isEmpty() || it.contains(normalizedQuery, ignoreCase = true) }
      .take(limit.coerceIn(1, 100))
      .map { RoundRobinAnswerDto(id = it, label = it, used = it in usedAnswers) }
      .toList()
    return ResponseEntity.ok(answers)
  }
}

data class RoundRobinAnswerDto(
  val id: String,
  val label: String,
  val used: Boolean,
)
