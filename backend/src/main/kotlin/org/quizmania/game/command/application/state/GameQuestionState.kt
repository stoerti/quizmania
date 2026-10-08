package org.quizmania.game.command.application.state

import org.axonframework.eventsourcing.annotation.EventCriteriaBuilder
import org.axonframework.eventsourcing.annotation.EventSourcingHandler
import org.axonframework.eventsourcing.annotation.reflection.EntityCreator
import org.axonframework.extension.spring.stereotype.EventSourced
import org.quizmania.game.api.*
import org.quizmania.game.command.application.domain.QuestionScoringPolicy
import org.quizmania.question.api.RoundRobinQuestion
import org.quizmania.question.api.QuestionType
import java.time.OffsetDateTime
import java.util.UUID

enum class QuestionPhase { OPEN, CLOSED, SCORED }

data class PlayerAnswer(val playerAnswerId: UUID, val gamePlayerId: GamePlayerId, val answer: String)

/** Complete lifecycle and mode-specific state for one question. */
@EventSourced(idType = UUID::class, tagKey = "gameQuestionId")
data class GameQuestionState private constructor(
  val asked: QuestionAskedEvent,
  val phase: QuestionPhase,
  private val recordedAnswers: List<PlayerAnswer>,
  private val recordedBuzzes: Map<GamePlayerId, OffsetDateTime>,
  val winner: GamePlayerId?,
  val windowId: UUID?,
  val evaluateAt: OffsetDateTime?,
  val roundRobinPlayerOrder: List<GamePlayerId>?,
  val roundRobinEliminatedPlayers: Set<GamePlayerId>,
  private val roundRobinResolvedPlayers: List<GamePlayerId>,
) {
  @EntityCreator
  constructor(event: QuestionAskedEvent) : this(
    asked = event,
    phase = QuestionPhase.OPEN,
    recordedAnswers = emptyList(),
    recordedBuzzes = emptyMap(),
    winner = null,
    windowId = null,
    evaluateAt = null,
    roundRobinPlayerOrder = null,
    roundRobinEliminatedPlayers = emptySet(),
    roundRobinResolvedPlayers = emptyList(),
  )

  val isOpen: Boolean get() = phase == QuestionPhase.OPEN
  val answers: List<PlayerAnswer> get() = recordedAnswers
  val answeredPlayers: Set<GamePlayerId> get() = recordedAnswers.mapTo(mutableSetOf()) { it.gamePlayerId }
  val buzzes: Map<GamePlayerId, OffsetDateTime> get() = recordedBuzzes

  @EventSourcingHandler
  fun evolve(event: QuestionAnsweredEvent): GameQuestionState = copy(
    recordedAnswers = recordedAnswers + PlayerAnswer(event.playerAnswerId, event.gamePlayerId, event.answer),
    roundRobinResolvedPlayers = if (asked.questionMode == GameQuestionMode.ROUND_ROBIN)
      roundRobinResolvedPlayers + event.gamePlayerId else roundRobinResolvedPlayers,
  )

  @EventSourcingHandler
  fun evolve(event: QuestionAnswerOverriddenEvent): GameQuestionState = copy(
    recordedAnswers = recordedAnswers.map {
      if (it.playerAnswerId == event.playerAnswerId)
        PlayerAnswer(event.playerAnswerId, event.gamePlayerId, event.answer)
      else it
    },
  )

  @EventSourcingHandler
  fun evolve(event: RoundRobinQuestionStartedEvent): GameQuestionState = copy(
    roundRobinPlayerOrder = event.playerOrder,
  )

  @EventSourcingHandler
  fun evolve(event: RoundRobinPlayerEliminatedEvent): GameQuestionState = copy(
    roundRobinEliminatedPlayers = roundRobinEliminatedPlayers + event.gamePlayerId,
    roundRobinResolvedPlayers = roundRobinResolvedPlayers + event.gamePlayerId,
  )

  @EventSourcingHandler
  fun evolve(event: QuestionBuzzedEvent): GameQuestionState =
    copy(recordedBuzzes = recordedBuzzes + (event.gamePlayerId to event.buzzerTimestamp))

  @EventSourcingHandler
  fun evolve(event: BuzzerCollectionStartedEvent): GameQuestionState =
    copy(windowId = event.windowId, evaluateAt = event.evaluateAt)

  @EventSourcingHandler
  fun evolve(event: QuestionBuzzerWonEvent): GameQuestionState =
    copy(winner = event.gamePlayerId, windowId = null, evaluateAt = null)

  @EventSourcingHandler
  fun evolve(event: QuestionBuzzerReopenedEvent): GameQuestionState =
    copy(winner = null, windowId = null, evaluateAt = null)

  @EventSourcingHandler
  fun evolve(event: QuestionClosedEvent): GameQuestionState =
    copy(phase = QuestionPhase.CLOSED, windowId = null, evaluateAt = null)

  @EventSourcingHandler
  fun evolve(event: QuestionScoredEvent): GameQuestionState = copy(phase = QuestionPhase.SCORED)

  fun decide(command: AnswerQuestionCommand, game: GameState, answerId: UUID): List<GameEvent> {
    game.assertStarted()
    assertInteractiveTarget(command.gameId)
    if (asked.questionMode != GameQuestionMode.COLLECTIVE)
      throw QuestionInBuzzerModeProblem(command.gameId, command.gameQuestionId)
    val player = eligiblePlayer(game, command.username)
    if (player in answeredPlayers)
      throw QuestionAlreadyAnsweredProblem(command.gameId, command.gameQuestionId, player)
    return listOf(QuestionAnsweredEvent(
      gameId = command.gameId,
      gameQuestionId = command.gameQuestionId,
      gamePlayerId = player,
      playerAnswerId = answerId,
      answer = command.answer,
      timeToAnswer = command.answerTimestamp.toInstant().toEpochMilli() -
        asked.questionTimestamp.toInstant().toEpochMilli(),
    ))
  }

  fun decide(command: StartRoundRobinQuestionCommand, game: GameState): List<GameEvent> {
    game.assertStarted()
    assertInteractiveTarget(command.gameId)
    assertRoundRobin()
    assertModerator(game, command.moderatorUsername)
    if (roundRobinPlayerOrder != null)
      throw RoundRobinProblem(command.gameId, command.gameQuestionId, "The player order was already selected")
    val eligiblePlayers = eligiblePlayers(game)
    if (eligiblePlayers.size < 2)
      throw RoundRobinProblem(command.gameId, command.gameQuestionId, "At least two players are required")
    if (command.playerOrder.size != command.playerOrder.toSet().size || command.playerOrder.toSet() != eligiblePlayers)
      throw RoundRobinProblem(command.gameId, command.gameQuestionId, "The player order must contain every eligible player exactly once")
    return listOf(RoundRobinQuestionStartedEvent(command.gameId, command.gameQuestionId, command.playerOrder))
  }

  fun decide(command: ResolveRoundRobinTurnCommand, game: GameState, answerId: UUID): List<GameEvent> {
    game.assertStarted()
    assertInteractiveTarget(command.gameId)
    assertRoundRobin()
    assertModerator(game, command.moderatorUsername)
    val player = currentRoundRobinPlayer(game)
    val expectedTurnNumber = roundRobinResolvedPlayers.size + 1
    if (command.turnNumber != expectedTurnNumber)
      throw RoundRobinProblem(command.gameId, command.gameQuestionId, "Expected turn $expectedTurnNumber")

    if (command.outcome == RoundRobinTurnOutcome.ACCEPT_ANSWER) {
      val question = asked.question as RoundRobinQuestion
      val selectedAnswer = command.answerId
        ?.takeIf(question.correctAnswers::contains)
        ?: throw RoundRobinProblem(command.gameId, command.gameQuestionId, "Select a valid answer")
      if (answers.any { it.answer == selectedAnswer })
        throw RoundRobinProblem(command.gameId, command.gameQuestionId, "The answer was already used")
      val answer = QuestionAnsweredEvent(
        gameId = command.gameId,
        gameQuestionId = command.gameQuestionId,
        gamePlayerId = player,
        playerAnswerId = answerId,
        answer = selectedAnswer,
        timeToAnswer = 0,
      )
      val updatedAnswers = answers + PlayerAnswer(answerId, player, selectedAnswer)
      val remaining = activeRoundRobinPlayers(game)
      return buildList {
        add(answer)
        if (remaining.size == 1 && hasStrictAnswerLead(player, updatedAnswers)) {
          add(QuestionClosedEvent(asked.gameId, asked.gameQuestionId))
          add(score(answers = updatedAnswers, survivor = player))
        }
      }
    }

    if (command.answerId != null)
      throw RoundRobinProblem(command.gameId, command.gameQuestionId, "An eliminated turn cannot contain an answer")
    val eliminated = RoundRobinPlayerEliminatedEvent(
      command.gameId, command.gameQuestionId, player, command.turnNumber,
    )
    val remaining = activeRoundRobinPlayers(game, roundRobinEliminatedPlayers + player)
    return buildList {
      add(eliminated)
      if (remaining.size == 1 && hasStrictAnswerLead(remaining.single())) {
        add(QuestionClosedEvent(asked.gameId, asked.gameQuestionId))
        add(score(survivor = remaining.single()))
      } else if (remaining.isEmpty()) {
        add(QuestionClosedEvent(asked.gameId, asked.gameQuestionId))
        add(score(survivor = null))
      }
    }
  }

  fun decide(command: BuzzQuestionCommand, game: GameState, now: OffsetDateTime, newWindowId: UUID): List<GameEvent> {
    game.assertStarted()
    assertInteractiveTarget(command.gameId)
    assertBuzzer()
    val player = eligiblePlayer(game, command.username)
    if (player in buzzes) throw QuestionAlreadyBuzzedProblem(command.gameId, command.gameQuestionId, player)
    val buzzerWindow = java.time.Duration.ofMillis(BUZZER_WINDOW_MILLIS)
    val timestamp = if (command.buzzerTimestamp.isBefore(now.minus(buzzerWindow))) now
    else command.buzzerTimestamp
    return buildList {
      add(QuestionBuzzedEvent(
        gameId = command.gameId,
        gameQuestionId = command.gameQuestionId,
        gamePlayerId = player,
        buzzerTimestamp = timestamp,
      ))
      if (windowId == null && winner == null) add(BuzzerCollectionStartedEvent(
        gameId = command.gameId,
        gameQuestionId = command.gameQuestionId,
        windowId = newWindowId,
        evaluateAt = now.plus(buzzerWindow),
      ))
    }
  }

  fun decide(command: EvaluateBuzzesCommand, game: GameState): List<GameEvent> {
    if (game.status != GameStatus.STARTED || asked.gameId != command.gameId || !isOpen ||
      winner != null || windowId != command.windowId) return emptyList()
    return listOf(selectBuzzer(game))
  }

  fun decide(command: AnswerBuzzerQuestionCommand, game: GameState, answerId: UUID): List<GameEvent> {
    game.assertStarted()
    assertInteractiveTarget(command.gameId)
    assertBuzzer()
    val currentWinner = winner ?: throw NoBuzzerWinnerProblem(command.gameId, command.gameQuestionId)
    if (currentWinner in answeredPlayers)
      throw QuestionAlreadyAnsweredProblem(command.gameId, command.gameQuestionId, currentWinner)
    val answer = QuestionAnsweredEvent(
      gameId = command.gameId,
      gameQuestionId = command.gameQuestionId,
      gamePlayerId = currentWinner,
      playerAnswerId = answerId,
      answer = if (command.answerCorrect) asked.question.correctAnswers.joinToString() else "",
      timeToAnswer = 0,
    )
    return buildList {
      add(answer)
      if (command.answerCorrect) {
        addAll(close(game, answers + PlayerAnswer(answer.playerAnswerId, currentWinner, answer.answer)))
      } else {
        add(selectBuzzer(game, answeredPlayers + currentWinner))
      }
    }
  }

  fun decide(command: CloseQuestionCommand, game: GameState): List<GameEvent> {
    game.assertStarted()
    assertBelongsTo(command.gameId)
    if (asked.questionMode == GameQuestionMode.ROUND_ROBIN)
      throw RoundRobinProblem(command.gameId, command.gameQuestionId, "A round-robin question ends when one player remains")
    return close(game)
  }

  fun decide(command: ExpireQuestionCommand, game: GameState): List<GameEvent> =
    if (game.status == GameStatus.STARTED && asked.gameId == command.gameId && isOpen &&
      asked.questionMode == GameQuestionMode.COLLECTIVE) close(game)
    else emptyList()

  fun decide(command: CompleteQuestionIfReadyCommand, game: GameState): List<GameEvent> {
    if (game.status != GameStatus.STARTED || asked.gameId != command.gameId || !isOpen) return emptyList()
    if (asked.questionMode == GameQuestionMode.COLLECTIVE && answeredPlayers.containsAll(eligiblePlayers(game)))
      return close(game)
    if (asked.questionMode == GameQuestionMode.ROUND_ROBIN && roundRobinPlayerOrder != null &&
      activeRoundRobinPlayers(game).isEmpty()) {
      return listOf(
        QuestionClosedEvent(asked.gameId, asked.gameQuestionId),
        score(survivor = null),
      )
    }
    return emptyList()
  }

  fun decide(command: OverrideAnswerCommand, game: GameState): List<GameEvent> {
    game.assertStarted()
    assertBelongsTo(command.gameId)
    if (asked.questionMode != GameQuestionMode.COLLECTIVE)
      throw QuestionInBuzzerModeProblem(command.gameId, command.gameQuestionId)
    if (phase == QuestionPhase.SCORED)
      throw QuestionAlreadyRatedProblem(command.gameId, command.gameQuestionId)
    val answer = recordedAnswers.singleOrNull { it.gamePlayerId == command.gamePlayerId }
      ?: throw AnswerNotFoundProblem(command.gameId, command.gameQuestionId, command.gamePlayerId)
    return listOf(QuestionAnswerOverriddenEvent(
      gameId = command.gameId,
      gameQuestionId = command.gameQuestionId,
      gamePlayerId = command.gamePlayerId,
      playerAnswerId = answer.playerAnswerId,
      answer = command.answer,
    ))
  }

  fun decide(command: ScoreQuestionCommand, game: GameState): List<GameEvent> {
    game.assertStarted()
    assertBelongsTo(command.gameId)
    if (isOpen) throw OtherQuestionStillOpenProblem(command.gameId)
    return listOf(score())
  }

  private fun close(game: GameState, answers: List<PlayerAnswer> = this.answers): List<GameEvent> {
    assertOpen()
    return buildList {
      add(QuestionClosedEvent(asked.gameId, asked.gameQuestionId))
      val waitsForReview = game.moderator != null &&
        asked.questionMode == GameQuestionMode.COLLECTIVE && asked.question.type == QuestionType.FREE_INPUT
      if (!waitsForReview) add(score(answers))
    }
  }

  private fun score(
    answers: List<PlayerAnswer> = this.answers,
    survivor: GamePlayerId? = roundRobinPlayerOrder?.singleOrNull { it !in roundRobinEliminatedPlayers },
  ): QuestionScoredEvent {
    if (phase == QuestionPhase.SCORED)
      throw QuestionAlreadyRatedProblem(asked.gameId, asked.gameQuestionId)
    return QuestionScoredEvent(
      gameId = asked.gameId,
      gameQuestionId = asked.gameQuestionId,
      points = QuestionScoringPolicy(asked.question, asked.questionMode, answers, survivor).resolvePoints(),
    )
  }

  private fun selectBuzzer(game: GameState, answered: Set<GamePlayerId> = answeredPlayers): GameEvent {
    val selected = buzzes.entries
      .filter { it.key in eligiblePlayers(game) && it.key !in answered }
      .minByOrNull { it.value }?.key
    return if (selected == null) QuestionBuzzerReopenedEvent(asked.gameId, asked.gameQuestionId)
    else QuestionBuzzerWonEvent(asked.gameId, asked.gameQuestionId, selected)
  }

  private fun eligiblePlayers(game: GameState): Set<GamePlayerId> =
    asked.eligiblePlayerIds.intersect(game.activePlayerIds)

  private fun eligiblePlayer(game: GameState, username: String): GamePlayerId {
    val player = game.player(username)
    if (player !in eligiblePlayers(game)) {
      throw GameProblem(
        game.gameId, "urn:quizmania:question:playerNotEligible",
        "Player joined after this question started",
      )
    }
    return player
  }

  private fun activeRoundRobinPlayers(
    game: GameState,
    eliminated: Set<GamePlayerId> = roundRobinEliminatedPlayers,
  ): List<GamePlayerId> = requireNotNull(roundRobinPlayerOrder) {
    "Round-robin question has not been started"
  }.filter { it in game.activePlayerIds && it !in eliminated }

  private fun currentRoundRobinPlayer(game: GameState): GamePlayerId {
    val order = roundRobinPlayerOrder
      ?: throw RoundRobinProblem(asked.gameId, asked.gameQuestionId, "Select the player order first")
    val active = activeRoundRobinPlayers(game)
    if (active.isEmpty())
      throw RoundRobinProblem(asked.gameId, asked.gameQuestionId, "The question has no active players")
    val lastResolved = roundRobinResolvedPlayers.lastOrNull() ?: return active.first()
    val lastIndex = order.indexOf(lastResolved)
    return (1..order.size).asSequence()
      .map { order[(lastIndex + it) % order.size] }
      .first { it in active }
  }

  private fun hasStrictAnswerLead(
    player: GamePlayerId,
    playerAnswers: List<PlayerAnswer> = answers,
  ): Boolean {
    val answerCounts = playerAnswers.groupingBy { it.gamePlayerId }.eachCount()
    val playerAnswersCount = answerCounts[player] ?: 0
    val highestOtherCount = roundRobinPlayerOrder.orEmpty()
      .asSequence()
      .filter { it != player }
      .maxOfOrNull { answerCounts[it] ?: 0 }
      ?: 0
    return playerAnswersCount > highestOtherCount
  }

  private fun assertModerator(game: GameState, username: String) {
    if (game.moderatorUsername != username)
      throw RoundRobinProblem(asked.gameId, asked.gameQuestionId, "Only the moderator can control a round-robin question")
  }

  private fun assertInteractiveTarget(gameId: GameId) {
    assertBelongsTo(gameId)
    assertOpen()
  }

  private fun assertOpen() {
    if (!isOpen) throw QuestionAlreadyClosedProblem(asked.gameId, asked.gameQuestionId)
  }

  private fun assertBelongsTo(gameId: GameId) {
    if (asked.gameId != gameId) throw QuestionNotFoundProblem(gameId, asked.gameQuestionId)
  }

  private fun assertBuzzer() {
    if (asked.questionMode != GameQuestionMode.BUZZER)
      throw QuestionNotInBuzzerModeProblem(asked.gameId, asked.gameQuestionId)
  }

  private fun assertRoundRobin() {
    if (asked.questionMode != GameQuestionMode.ROUND_ROBIN || asked.question !is RoundRobinQuestion)
      throw RoundRobinProblem(asked.gameId, asked.gameQuestionId, "Question is not a round-robin question")
  }

  companion object {
    private const val BUZZER_WINDOW_MILLIS = 500L

    @JvmStatic
    @EventCriteriaBuilder
    fun resolve(id: UUID) = criteria(
      "gameQuestionId", id,
      QuestionAskedEvent::class.java, QuestionAnsweredEvent::class.java,
      RoundRobinQuestionStartedEvent::class.java, RoundRobinPlayerEliminatedEvent::class.java,
      QuestionAnswerOverriddenEvent::class.java, QuestionBuzzedEvent::class.java,
      BuzzerCollectionStartedEvent::class.java, QuestionBuzzerWonEvent::class.java,
      QuestionBuzzerReopenedEvent::class.java, QuestionClosedEvent::class.java,
      QuestionScoredEvent::class.java,
    )
  }
}
