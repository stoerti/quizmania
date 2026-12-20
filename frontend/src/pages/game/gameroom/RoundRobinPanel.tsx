import {Autocomplete, Box, Button, IconButton, Paper, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography} from '@mui/material'
import ArrowDownward from '@mui/icons-material/ArrowDownward'
import ArrowUpward from '@mui/icons-material/ArrowUpward'
import Cancel from '@mui/icons-material/Cancel'
import React, {useCallback, useEffect, useMemo, useRef, useState} from 'react'
import Countdown from 'react-countdown'
import {Game, GameQuestion, QuestionStatus} from '../../../domain/GameModel'
import {gameCommandService, RoundRobinAnswer} from '../../../services/GameCommandService'
import {QuestionCountdownBar} from '../question/QuestionCountdownBar'
import {QuestionPhrasePanel} from '../question/QuestionPhrasePanel'
import {reconcileRoundRobinPlayerOrder} from './RoundRobinPlayerOrder'

type RoundRobinPanelProps = {
  game: Game,
  question: GameQuestion,
  moderator?: boolean,
  playerId?: string,
}

export const RoundRobinPanel = ({game, question, moderator = false, playerId}: RoundRobinPanelProps) => {
  const eligibleJoinedPlayerIds = useMemo(() => game.players
    .filter(player => question.eligiblePlayerIds.includes(player.id))
    .map(player => player.id), [game.players, question.eligiblePlayerIds])
  const [playerOrder, setPlayerOrder] = useState(eligibleJoinedPlayerIds)
  const [answers, setAnswers] = useState<RoundRobinAnswer[]>([])
  const [selectedAnswer, setSelectedAnswer] = useState<RoundRobinAnswer | null>(null)
  const [answerMenuOpen, setAnswerMenuOpen] = useState(false)
  const answerInput = useRef<HTMLInputElement>(null)
  const latestAnswerRequest = useRef(0)

  useEffect(() => {
    setPlayerOrder(current => reconcileRoundRobinPlayerOrder(current, eligibleJoinedPlayerIds))
  }, [eligibleJoinedPlayerIds])

  const loadAnswers = useCallback(async (query: string) => {
    const request = ++latestAnswerRequest.current
    const result = await gameCommandService.findRoundRobinAnswers(game.id, question.gameQuestionId, query)
    if (request === latestAnswerRequest.current) setAnswers(result)
  }, [game.id, question.gameQuestionId])

  useEffect(() => {
    if (!moderator || question.roundRobinPlayerOrder.length === 0) return
    void loadAnswers('')
  }, [loadAnswers, moderator, question.roundRobinPlayerOrder.length, question.answers.length])

  useEffect(() => {
    if (!moderator || question.roundRobinPlayerOrder.length === 0) return
    answerInput.current?.focus()
  }, [moderator, question.roundRobinPlayerOrder.length, question.answers.length,
    question.roundRobinEliminatedPlayerIds.length])

  const acceptSelectedAnswer = useCallback(async () => {
    if (selectedAnswer === null) return
    await gameCommandService.resolveRoundRobinTurn(
      game.id, question.gameQuestionId, question.roundRobinTurnNumber(), 'ACCEPT_ANSWER', selectedAnswer.id,
    )
    setSelectedAnswer(null)
    answerInput.current?.focus()
  }, [game.id, question, selectedAnswer])

  const eliminateCurrentPlayer = useCallback(async () => {
    await gameCommandService.resolveRoundRobinTurn(
      game.id, question.gameQuestionId, question.roundRobinTurnNumber(), 'ELIMINATE',
    )
    setSelectedAnswer(null)
    answerInput.current?.focus()
  }, [game.id, question])

  const move = (index: number, offset: number) => {
    const next = [...playerOrder]
    const target = index + offset
    ;[next[index], next[target]] = [next[target], next[index]]
    setPlayerOrder(next)
  }

  const joinedPlayerIds = game.players.map(player => player.id)
  const activePlayerIds = question.roundRobinTurnOrder(joinedPlayerIds)
  const [currentPlayerId, nextPlayerId] = activePlayerIds
  const currentPlayer = currentPlayerId === undefined ? undefined : game.findPlayerName(currentPlayerId)
  const inProgress = question.status === QuestionStatus.OPEN
  const isPlayerView = playerId !== undefined
  const isSpectatorView = !moderator && !isPlayerView
  const countdown = inProgress && currentPlayerId !== undefined && question.questionTimeout > 0 &&
    <RoundRobinCountdown key={`${question.gameQuestionId}:${question.roundRobinTurnNumber()}:${currentPlayerId}`}
                         duration={question.questionTimeout}/>

  let moderatorControls
  if (moderator && question.roundRobinPlayerOrder.length === 0) {
    moderatorControls = <Paper sx={{p: 2}}>
      <Typography variant="h6">Choose player order</Typography>
      <Stack spacing={1}>
        {playerOrder.map((id, index) => <Box key={id} sx={{display: 'flex', alignItems: 'center', gap: 1}}>
          <Typography sx={{flexGrow: 1}}>{game.findPlayerName(id)}</Typography>
          <IconButton aria-label={`Move ${game.findPlayerName(id)} up`} disabled={index === 0}
                      onClick={() => move(index, -1)}><ArrowUpward/></IconButton>
          <IconButton aria-label={`Move ${game.findPlayerName(id)} down`} disabled={index === playerOrder.length - 1}
                      onClick={() => move(index, 1)}><ArrowDownward/></IconButton>
        </Box>)}
        <Button id="startRoundRobin" variant="contained"
                onClick={() => gameCommandService.startRoundRobinQuestion(game.id, question.gameQuestionId, playerOrder)}>
          Start round robin
        </Button>
      </Stack>
    </Paper>
  } else if (moderator) {
    moderatorControls = <Paper id="roundRobinModeratorControls" sx={{p: 2}}>
      <Stack spacing={2}>
        <Autocomplete
          id="roundRobinAnswer"
          options={answers}
          value={selectedAnswer}
          getOptionLabel={option => option.label}
          isOptionEqualToValue={(option, value) => option.id === value.id}
          getOptionDisabled={option => option.used}
          onChange={(_, value) => setSelectedAnswer(value)}
          onInputChange={(_, value, reason) => {
            if (reason === 'input') setSelectedAnswer(null)
            void loadAnswers(value)
          }}
          onOpen={() => setAnswerMenuOpen(true)}
          onClose={() => setAnswerMenuOpen(false)}
          onKeyDown={event => {
            if (event.key !== 'Enter' || selectedAnswer === null || answerMenuOpen) return
            event.preventDefault()
            void acceptSelectedAnswer()
          }}
          renderOption={(props, option) => <li {...props}>{option.label}{option.used ? ' (already used)' : ''}</li>}
          renderInput={params => <TextField {...params} inputRef={answerInput} autoFocus label="Correct answer"/>}
        />
        <Stack id="roundRobinResolutionActions" direction="row" spacing={1}>
          <Button id="acceptRoundRobinAnswer" variant="contained" color="success" disabled={selectedAnswer === null}
                  sx={{flex: '7 1 0', minWidth: 0, whiteSpace: 'nowrap'}}
                  onClick={() => void acceptSelectedAnswer()}>Accept answer</Button>
          <Button id="eliminateRoundRobinPlayer" variant="contained" color="error"
                  sx={{flex: '3 1 0', minWidth: 0, whiteSpace: 'nowrap'}}
                  onClick={() => void eliminateCurrentPlayer()}>No answer</Button>
        </Stack>
      </Stack>
    </Paper>
  }

  if (isPlayerView) {
    const ruledOut = question.roundRobinEliminatedPlayerIds.includes(playerId)
    const turnsUntilPlayer = activePlayerIds.indexOf(playerId)
    return <Stack spacing={2} sx={{width: '100%', maxWidth: 420}}>
      {playerId === currentPlayerId && countdown}
      <Paper sx={{p: 3, textAlign: 'center'}}>
        <Typography variant="overline">Question points</Typography>
        <Typography id="roundRobinPlayerPoints" variant="h2">
          {roundRobinPoints(question, playerId, activePlayerIds)}
        </Typography>
        <Typography id="roundRobinPlayerStatus" variant="h5" color={ruledOut ? 'error' : 'success.main'}>
          {ruledOut ? 'Ruled out' : 'Still in the game'}
        </Typography>
        {inProgress && turnsUntilPlayer > 0 && <Box sx={{mt: 2}}>
          <Typography variant="body1">Current player: {currentPlayer}</Typography>
          <Typography variant="body2">your turn in {turnsUntilPlayer}</Typography>
        </Box>}
      </Paper>
    </Stack>
  }

  return <Stack spacing={2} alignItems={isSpectatorView ? 'center' : undefined}
                sx={{width: '100%', maxWidth: isSpectatorView ? 1200 : 520}}>
    <Box sx={{width: '100%', maxWidth: 650}}>
      <QuestionPhrasePanel gameQuestion={question}/>
      {countdown}
    </Box>
    {question.roundRobinPlayerOrder.length > 0 && <Paper sx={{
      p: 2,
      textAlign: 'center',
      width: '100%',
      maxWidth: isSpectatorView ? 650 : undefined,
    }}>
      <Typography variant="body1">Current player</Typography>
      <Typography id="roundRobinCurrentPlayer" variant="h3">{currentPlayer}</Typography>
      {inProgress && nextPlayerId !== undefined &&
        <Typography variant="body2">Next: {game.findPlayerName(nextPlayerId)}</Typography>}
    </Paper>}
    {moderatorControls}
    {question.roundRobinPlayerOrder.length > 0 && (moderator
      ? <RoundRobinModeratorTable game={game} question={question} playerIds={question.roundRobinPlayerOrder}
                                  activePlayerIds={activePlayerIds}/>
      : <RoundRobinAnswerTable game={game} question={question} playerIds={question.roundRobinPlayerOrder}
                               activePlayerIds={activePlayerIds}/>)}
  </Stack>
}

const RoundRobinCountdown = ({duration}: {duration: number}) => {
  const [deadline] = useState(() => Date.now() + duration)
  return <Countdown
    date={deadline}
    intervalDelay={0}
    precision={3}
    renderer={({total}) => <QuestionCountdownBar timeLeft={total} totalTime={duration}/>}
  />
}

const POINTS_PER_ANSWER = 5
const SURVIVOR_BONUS = 10

const roundRobinPoints = (question: GameQuestion, playerId: string, activePlayerIds: string[]) => {
  const answerPoints = question.answers.filter(answer => answer.gamePlayerId === playerId).length * POINTS_PER_ANSWER
  const survivorPoints = question.status !== QuestionStatus.OPEN &&
    activePlayerIds.length === 1 && activePlayerIds[0] === playerId ? SURVIVOR_BONUS : 0
  return answerPoints + survivorPoints
}

const RoundRobinModeratorTable = ({game, question, playerIds, activePlayerIds}: {
  game: Game,
  question: GameQuestion,
  playerIds: string[],
  activePlayerIds: string[],
}) => <Table size="small" aria-label="Round robin player standings" sx={{
  '& .MuiTableCell-root': {py: 1},
  '& .MuiTableHead-root .MuiTableCell-root': {fontWeight: 700},
}}>
  <TableHead><TableRow>
    <TableCell>Player</TableCell>
    <TableCell align="right">Question points</TableCell>
    <TableCell align="right">Status</TableCell>
  </TableRow></TableHead>
  <TableBody>{playerIds.map(id => {
    const ruledOut = !activePlayerIds.includes(id)
    return <TableRow key={id}>
      <TableCell>{game.findPlayerName(id)}</TableCell>
      <TableCell align="right">{roundRobinPoints(question, id, activePlayerIds)}</TableCell>
      <TableCell align="right" sx={{color: ruledOut ? 'error.main' : 'success.main'}}>
        {ruledOut ? 'Ruled out' : 'In game'}
      </TableCell>
    </TableRow>
  })}</TableBody>
</Table>

const RoundRobinAnswerTable = ({game, question, playerIds, activePlayerIds}: {
  game: Game,
  question: GameQuestion,
  playerIds: string[],
  activePlayerIds: string[],
}) => {
  const answers = playerIds.map(id => question.answers.filter(answer => answer.gamePlayerId === id))
  const rows = Math.max(1, ...answers.map((playerAnswers, index) =>
    playerAnswers.length + (activePlayerIds.includes(playerIds[index]) ? 0 : 1)))
  return <Table size="small" aria-label="Round robin answers" sx={{
    width: '100%',
    tableLayout: 'fixed',
    '& .MuiTableCell-root': {borderBottom: 0, px: 1, py: 0.5},
    '& .MuiTableHead-root .MuiTableCell-root': {
      borderBottom: 1,
      borderColor: 'divider',
      fontWeight: 700,
      py: 0.75,
    },
  }}>
    <TableHead><TableRow>{playerIds.map(id => <TableCell key={id} align="center">{game.findPlayerName(id)}</TableCell>)}</TableRow></TableHead>
    <TableBody>
      {Array.from({length: rows}, (_, row) => <TableRow key={row}>{answers.map((playerAnswers, column) => {
        const playerId = playerIds[column]
        const ruledOut = !activePlayerIds.includes(playerId)
        const isEliminationRow = ruledOut && row === playerAnswers.length
        return <TableCell key={playerId} align="center">
          {isEliminationRow
            ? <Cancel color="error" aria-label={`${game.findPlayerName(playerId)} eliminated`}/>
            : playerAnswers[row]?.answer}
        </TableCell>
      })}</TableRow>)}
    </TableBody>
  </Table>
}
