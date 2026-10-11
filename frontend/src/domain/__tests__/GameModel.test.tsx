import { describe, expect, test } from 'vitest';
import {
  GameCreatedEvent,
  GameQuestionMode,
  GameStartedEvent,
  QuestionAnsweredEvent, QuestionAnswerOverriddenEvent,
  QuestionAskedEvent, QuestionBuzzerReopenedEvent, QuestionClosedEvent, QuestionScoredEvent,
  QuestionType,
  PlayerJoinedGameEvent,
  PlayerLeftGameEvent
} from '../../services/GameEventTypes';
import { Game, GameStatus } from '../GameModel';

describe('testing game read model', () => {
  test('departed players keep their recorded answers, names, and scores', () => {
    let game = new Game(gameCreatedEvent())
      .onPlayerJoined(playerAddedEvent("player2", "Player 2"))
      .onQuestionAsked(questionAsked("question1", 1, "Question", "Correct"))
      .onQuestionAnswered(questionAnswered("question1", "player2", "answer1", "Correct"))
      .onPlayerLeft(playerRemovedEvent("player2", "Player 2"))
      .onQuestionScored(questionScored("question1", {"player2": 10}));
    expect(game.players).toHaveLength(0);
    expect(game.currentQuestion!.answers).toHaveLength(1);
    expect(game.findPlayerName("player2")).toBe("Player 2");
    expect(game.findPlayerPoints("player2")).toBe(10);
  });

  test('joining does not change the eligibility snapshot of the current question', () => {
    const game = new Game(gameCreatedEvent())
      .onQuestionAsked(questionAsked("question1", 1, "Question", "Correct"))
      .onPlayerJoined(playerAddedEvent("late", "Late joiner"));
    expect(game.players).toHaveLength(1);
    expect(game.currentQuestion!.eligiblePlayerIds).not.toContain("late");
  });

  test('newly created game should have status CREATED', () => {
    const event: GameCreatedEvent = gameCreatedEvent()
    const game = new Game(event)

    expect(game.status).toBe(GameStatus.CREATED);
  });

  test('optional payload values are normalized at the model boundary', () => {
    let game = new Game({
      ...gameCreatedEvent(),
      config: {questionSetId: "questionSet1"},
      moderator: null,
    })

    game = game.onRoundStarted({
      gameId: "game1",
      gameRoundId: "round1",
      roundNumber: 1,
      roundName: "Round 1",
      roundConfig: {},
      questions: [],
    })
    game = game.onQuestionAsked(questionAsked("question1", 1, "Question", "Answer"))

    expect(game.config.maxPlayers).toBe(10)
    expect(game.moderator).toBeNull()
    expect(game.currentRound?.roundConfig).toEqual({useBuzzer: false, secondsToAnswer: 30})
    expect(game.currentQuestion?.question.imagePath).toBeNull()
    expect(game.currentQuestion?.question.answerImagePath).toBeNull()
  });

  test('started game should have status STARTED', () => {
    const event: GameCreatedEvent = gameCreatedEvent()
    let game = new Game(event)

    game = game.onGameStarted(gameStartedEvent())

    expect(game.status).toBe(GameStatus.STARTED);
  });

  test('added players should appear in player list', () => {
    let game = new Game(gameCreatedEvent())

    game = game.onPlayerJoined(playerAddedEvent("player2", "Player 2"))
    game = game.onPlayerJoined(playerAddedEvent("player3", "Player 3"))
    game = game.onPlayerJoined(playerAddedEvent("player4", "Player 4"))

    expect(game.players.length).toBe(3);
    expect(game.players.find(p => p.id == "player2")).toBeDefined()
    expect(game.players.find(p => p.id == "player3")).toBeDefined()
    expect(game.players.find(p => p.id == "player4")).toBeDefined()
  });

  test('removed player should not appear in filled user list', () => {
    let game = new Game(gameCreatedEvent())

    game = game.onPlayerJoined(playerAddedEvent("player2", "Player 2"))
    game = game.onPlayerJoined(playerAddedEvent("player3", "Player 3"))
    game = game.onPlayerJoined(playerAddedEvent("player4", "Player 4"))

    game = game.onPlayerLeft(playerRemovedEvent("player2", "Player 2"))

    expect(game.players.length).toBe(2);
    expect(game.players.find(p => p.id == "player2")).not.toBeDefined()
    expect(game.players.find(p => p.id == "player3")).toBeDefined()
    expect(game.players.find(p => p.id == "player4")).toBeDefined()
  });

  test('asked question should appear in question list', () => {
    let game = new Game(gameCreatedEvent())
    game = game.onPlayerJoined(playerAddedEvent("player2", "Player 2"))

    game = game.onQuestionAsked(questionAsked("question1", 1, "Foo1", "Bar1"))
    game = game.onQuestionAsked(questionAsked("question2", 2, "Foo2", "Bar2"))
    game = game.onQuestionAsked(questionAsked("question3", 3, "Foo3", "Bar3"))

    expect(game.currentQuestion).toBeDefined();
    expect(game.currentQuestion?.gameQuestionId).toBe("question3");
    expect(game.currentQuestion?.question.phrase).toBe("Foo3");
  });

  test('question can be answered', () => {
    let game = new Game(gameCreatedEvent())
    game = game.onPlayerJoined(playerAddedEvent("player2", "Player 2"))
    game = game.onQuestionAsked(questionAsked("question1", 1, "Foo1", "Bar1"))

    game = game.onQuestionAnswered(questionAnswered("question1", "player2", "answer01_02", "bla"))

    expect(game.currentQuestion).toBeDefined();
    expect(game.currentQuestion?.answers.length).toBe(1);

    expect(game.currentQuestion!.answers).toHaveLength(1)
    expect(game.currentQuestion!.answers[0].answer).toBe("bla");
  });

  test('question can be rated', () => {
    let game = new Game(gameCreatedEvent())
    game = game.onPlayerJoined(playerAddedEvent("player2", "Player 2"))
    game = game.onPlayerJoined(playerAddedEvent("player3", "Player 3"))
    game = game.onQuestionAsked(questionAsked("question1", 1, "Foo1", "Bar1"))

    game = game.onQuestionAnswered(questionAnswered("question1", "player2", "answer01_02", "bla"))
    game = game.onQuestionAnswered(questionAnswered("question1", "player3", "answer01_03", "foo"))

    game = game.onQuestionScored(questionScored("question1", {
      "player2": 10
    }
    ));

    expect(game.currentQuestion?.answers.length).toBe(2);
    expect(game.findPlayerPoints("player2")).toBe(10)
    expect(game.findPlayerPoints("player3")).toBe(0)
  });

  test('buzzer should be reopened when answer is wrong', () => {
    let game = new Game(gameCreatedEvent())
    game = game.onPlayerJoined(playerAddedEvent("player2", "Player 2"))
    game = game.onPlayerJoined(playerAddedEvent("player3", "Player 3"))
    game = game.onQuestionAsked(questionAsked("question1", 1, "Foo1", "Bar1"))

    // Simulate first player buzzing and becoming the winner
    game = game.onQuestionBuzzed(questionBuzzed("question1", "player2"))
    game = game.onQuestionBuzzerWon(questionBuzzerWon("question1", "player2"))
    
    expect(game.currentQuestion?.currentBuzzWinnerId).toBe("player2")
    expect(game.currentQuestion?.buzzedPlayerIds).toHaveLength(1)

    // Simulate buzzer being reopened after wrong answer
    game = game.onQuestionBuzzerReopened(questionBuzzerReopened("question1"))
    
    expect(game.currentQuestion?.currentBuzzWinnerId).toBeUndefined()
    expect(game.currentQuestion?.buzzedPlayerIds).toHaveLength(0)
  });
});

function gameCreatedEvent(): GameCreatedEvent {
  return {
    gameId: "game1",
    name: "Game 1",
    config: {
      maxPlayers: 10,
      questionSetId: "questionSet1",
    },
    creator: "player1",
    moderator: null,
    rounds: [
      {
        name: "Round 1",
        roundConfig: {
          useBuzzer: true,
          secondsToAnswer: 10,
        },
        questions: []
      }
    ]
  }
}

function gameStartedEvent(): GameStartedEvent {
  return {
    gameId: "game1",
  }
}

function playerAddedEvent(id: string, name: string): PlayerJoinedGameEvent {
  return {
    gameId: "game1",
    gamePlayerId: id,
    username: name,
  }
}

function playerRemovedEvent(id: string, name: string): PlayerLeftGameEvent {
  return {
    gameId: "game1",
    gamePlayerId: id,
    username: name,
  }
}

function questionAsked(id: string, number: number, phrase: string, answer: string): QuestionAskedEvent {
  return {
    gameId: "game1",
    gameQuestionId: id,
    gameRoundId: "round1",
    eligiblePlayerIds: ["player1", "player2"],
    roundNumber: number,
    roundQuestionNumber: number,
    questionTimestamp: new Date().toISOString(),
    timeToAnswer: 10000,
    questionMode: GameQuestionMode.BUZZER,
    question: {
      type: QuestionType.FREE_INPUT,
      id: id,
      phrase: phrase,
      correctAnswers: [answer],
    },
  }
}

function questionAnswered(id: string, playerId: string, answerId: string, answer: string): QuestionAnsweredEvent {
  return {
    gameId: "game1",
    gameQuestionId: id,
    gamePlayerId: playerId,
    playerAnswerId: answerId,
    answer: answer,
    timeToAnswer: 0,
  }
}

function questionAnswerOverridden(id: string, playerId: string, answerId: string, answer: string): QuestionAnswerOverriddenEvent {
  return {
    gameId: "game1",
    gameQuestionId: id,
    gamePlayerId: playerId,
    playerAnswerId: answerId,
    answer: answer,
  }
}

function questionClosed(id: string): QuestionClosedEvent {
  return {
    gameId: "game1",
    gameQuestionId: id,
  }
}

function questionScored(id: string, points: { [key: string]: number }): QuestionScoredEvent {
  return {
    gameId: "game1",
    gameQuestionId: id,
    points: points,
  }
}

function questionBuzzed(id: string, playerId: string) {
  return {
    gameId: "game1",
    gameQuestionId: id,
    gamePlayerId: playerId,
    buzzerTimestamp: new Date().toISOString(),
  }
}

function questionBuzzerWon(id: string, playerId: string) {
  return {
    gameId: "game1",
    gameQuestionId: id,
    gamePlayerId: playerId,
  }
}

function questionBuzzerReopened(id: string): QuestionBuzzerReopenedEvent {
  return {
    gameId: "game1",
    gameQuestionId: id,
  }
}
