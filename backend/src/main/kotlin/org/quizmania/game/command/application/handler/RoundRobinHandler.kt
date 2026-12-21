package org.quizmania.game.command.application.handler

import org.axonframework.messaging.commandhandling.annotation.CommandHandler
import org.axonframework.messaging.eventhandling.gateway.EventAppender
import org.axonframework.modelling.annotation.InjectEntity
import org.quizmania.api.command.ResolveRoundRobinTurnCommand
import org.quizmania.api.command.StartRoundRobinQuestionCommand
import org.quizmania.game.command.application.state.GameQuestionState
import org.quizmania.game.command.application.state.GameState
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RoundRobinHandler : GameCommandHandler() {
  @CommandHandler
  fun handle(
    command: StartRoundRobinQuestionCommand,
    @InjectEntity game: GameState,
    @InjectEntity(idProperty = "gameQuestionId") question: GameQuestionState,
    appender: EventAppender,
  ) {
    appender.append(question.decide(command, game))
  }

  @CommandHandler
  fun handle(
    command: ResolveRoundRobinTurnCommand,
    @InjectEntity game: GameState,
    @InjectEntity(idProperty = "gameQuestionId") question: GameQuestionState,
    appender: EventAppender,
  ) {
    appender.append(question.decide(command, game, UUID.randomUUID()))
  }
}
