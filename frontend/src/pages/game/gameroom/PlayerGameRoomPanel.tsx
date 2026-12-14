import {Game, Player, QuestionStatus, RoundStatus} from "../../../domain/GameModel";
import {gameCommandService, GameException} from "../../../services/GameCommandService";
import {Box, Button, CircularProgress, Paper, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography} from "@mui/material";
import {QuestionContainer} from "../question/QuestionContainer";
import PlayArrow from "@mui/icons-material/PlayArrow";
import React from "react";
import {QuestionPhrasePanel} from "../question/QuestionPhrasePanel";
import {GameQuestionMode} from "../../../services/GameEventTypes";
import {BuzzerQuestionContainer} from "../question/BuzzerQuestionContainer";
import {useSnackbar} from "notistack";
import {CorrectAnswerContainer} from "../question/CorrectAnswerContainer";
import {Scoreboard, ScoreboardMode} from "./Scoreboard.tsx";
import {useUsername} from "../../../hooks/useUsername.ts";
import {StartRoundPanel} from "./StartRoundPanel.tsx";
import {ScoredQuestionResult} from "./ScoredQuestionResult.tsx";
import {formatAnswerForDisplay} from "../../../utils/answerFormatter.ts";
import {RoundRobinPanel} from "./RoundRobinPanel.tsx";

export type PlayerGameRoomPanelProps = {
  game: Game,
  player: Player,
}


export const PlayerGameRoomPanel = ({game, player}: PlayerGameRoomPanelProps) => {
  const {enqueueSnackbar} = useSnackbar()
  const {username} = useUsername()

  const question = game.currentQuestion
  const round = game.currentRound

  if (round === undefined) {
    return <div>Waiting for first round</div>
  } else if (round.status === RoundStatus.OPEN) {
    if (question === undefined) {
      return <StartRoundPanel game={game} isModerator={player.name === game.creator}/>
    } else if (question.status === QuestionStatus.OPEN) {
      if (!question.eligiblePlayerIds.includes(player.id)) {
        return <Typography>Waiting for the next question</Typography>
      }
      if (question.questionMode === GameQuestionMode.ROUND_ROBIN) {
        return <RoundRobinPanel game={game} question={question} playerId={player.id}/>
      }
      if (question.hasPlayerAlreadyAnswered(player.id)) {
        return <Stack spacing={2} alignItems={"center"}>
          <QuestionPhrasePanel gameQuestion={question}/>
          <Paper sx={{padding: 2}}>
            <Box sx={{display: 'block', m: 'auto', alignContent: 'center'}}>
              <Typography sx={{flex: '1 1 100%', textAlign: 'center'}} variant="h4" component="div">
                {question.answers.filter(answer => game.players.some(player => player.id === answer.gamePlayerId)).length} of {game.players.filter(player => question.eligiblePlayerIds.includes(player.id)).length} players answered
              </Typography>
              <Box sx={{display: 'flex', justifyContent: 'center'}}>
                <CircularProgress/>
              </Box>
            </Box>
          </Paper>
        </Stack>
      } else {
        if (question.questionMode === GameQuestionMode.COLLECTIVE) {
          const onAnswerQuestion = async (answer: string) => {
            try {
              await gameCommandService.answerQuestion({
                gameId: game.id,
                gameQuestionId: question.gameQuestionId,
                answer: answer
              })
            } catch (error) {
              if (error instanceof GameException) {
                enqueueSnackbar(error.message)
              }
            }
          }

          return <QuestionContainer gameQuestion={question} onAnswerQuestion={onAnswerQuestion}/>
        } else if (question.questionMode === GameQuestionMode.BUZZER) {
          const onBuzzQuestion = async () => {
            try {
              await gameCommandService.buzzQuestion({
                gameId: game.id,
                gameQuestionId: question.gameQuestionId
              })
            } catch (error) {
              if (error instanceof GameException) {
                enqueueSnackbar(error.message)
              }
            }
          }
          return <BuzzerQuestionContainer gameQuestion={question} player={player} onBuzzQuestion={onBuzzQuestion}/>
        } else {
          return <div>Unknown gameQuestionMode {question.questionMode}</div>
        }
      }
    } else if (question.status === QuestionStatus.CLOSED) {
      if (question.questionMode === GameQuestionMode.ROUND_ROBIN) {
        return <RoundRobinPanel game={game} question={question} playerId={player.id}/>
      }
      return <Stack spacing={2} alignItems={"center"}>
        <QuestionPhrasePanel gameQuestion={question}/>
        <CorrectAnswerContainer correctAnswers={question.question.correctAnswers}/>
        <Table aria-label="simple table">
          <TableHead>
            <TableRow>
              <TableCell>Username</TableCell>
              <TableCell>Answer</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {[...question.answers].sort((a1, a2) => game.findPlayerName(a1.gamePlayerId).localeCompare(game.findPlayerName(a2.gamePlayerId))).map(answer => {
              return (
                <TableRow key={answer.id} sx={{'&:last-child td, &:last-child th': {border: 0}}}>
                  <TableCell component="th" scope="row">
                    <Typography variant="body1" component="div">
                      {game.findPlayerName(answer.gamePlayerId)}
                    </Typography>
                  </TableCell>
                  <TableCell component="th" scope="row">
                    <Typography variant="body1" component="div">
                      {formatAnswerForDisplay(answer.answer, question.question.type)}
                    </Typography>
                  </TableCell>
                </TableRow>
              )
            })}
          </TableBody>
        </Table>
      </Stack>

    } else if (question.status === QuestionStatus.SCORED) {
      let nextButton;
      const onNextQuestion = async () => {
        try {
          await gameCommandService.askNextQuestion(game.id)
        } catch (error) {
          if (error instanceof GameException) {
            enqueueSnackbar(error.message)
          }
        }
      }

      if (question.status === QuestionStatus.SCORED && game.creator === username) {
        nextButton = <div style={{display: "flex", alignItems: "center"}}>
          <Button id="nextQuestion" sx={{margin: 'auto'}} startIcon={<PlayArrow/>} variant="contained"
                  onClick={onNextQuestion}>Next question</Button>
        </div>
      }
      return <Stack spacing={2} alignItems={"center"}>
        <QuestionPhrasePanel gameQuestion={question}/>
        {question.questionMode !== GameQuestionMode.ROUND_ROBIN &&
          <CorrectAnswerContainer correctAnswers={question.question.correctAnswers}/>}
        {nextButton}
        <Scoreboard game={game} mode={ScoreboardMode.QUESTION}/>
      </Stack>

    }
  } else if (round.status === RoundStatus.SCORED) {
    let closeRoundButton;
    if (game.creator === username) {
      const onCloseRound = async () => {
        try {
          await gameCommandService.closeRound(game.id)
        } catch (error) {
          if (error instanceof GameException) {
            enqueueSnackbar(error.message)
          }
        }
      }
      closeRoundButton = <div style={{display: "flex", alignItems: "center"}}>
        <Button id="closeRound" sx={{margin: 'auto'}} startIcon={<PlayArrow/>} variant="contained"
                onClick={onCloseRound}>Close Round</Button>
      </div>
    }
    return <Stack spacing={2} alignItems={"center"}>
      {closeRoundButton}
      <Typography variant="h4" component="div">
        Round {round.roundNumber} Scoreboard
      </Typography>
      <Scoreboard game={game} mode={ScoreboardMode.ROUND}/>
    </Stack>
  }
}
