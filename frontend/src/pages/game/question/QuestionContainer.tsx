import {GameQuestion} from "../../../domain/GameModel";
import {Box, Button, Stack, TextField, useTheme, IconButton} from "@mui/material";
import React, {useState} from "react";
import {QuestionPhrasePanel} from "./QuestionPhrasePanel";
import Countdown from "react-countdown";
import {QuestionCountdownBar} from "./QuestionCountdownBar";
import {QuestionType} from "../../../services/GameEventTypes";
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward';

export type MultipleChoiceAnswerContainerProps = {
  answerOptions: string[]
  onAnswerQuestion: (answer: string) => void
}

export const MultipleChoiceAnswerContainer = ({answerOptions, onAnswerQuestion}: MultipleChoiceAnswerContainerProps) => {
  const [selected, setSelected] = useState([] as string[])
  const theme = useTheme()

  const selectAnswer = (answer: string) => {
    setSelected([answer, ...selected])
  }

  const deselectAnswer = (answer: string) => {
    setSelected(selected.filter((a) => a !== answer))
  }

  const submitAnswer = () => {
    const answerString = selected.join(", ")
    onAnswerQuestion(answerString)
  }

  return <Stack spacing={2} direction="column" justifyContent="center" alignItems="center" useFlexGap
                flexWrap="wrap">
    {answerOptions.map((answer, index) => {
        const isSelected = selected.includes(answer)
        if (isSelected) {
          return <Button key={index} variant="contained" sx={{width: '80%', maxWidth: '300px'}} onClick={() => deselectAnswer(answer)}>{answer}</Button>
        } else {
          return <Button key={index} variant="outlined" sx={{width: '80%', maxWidth: '300px', backgroundColor: theme.palette.error.main}} onClick={() => selectAnswer(answer)}>{answer}</Button>
        }
      }
    )}

    <Button key='send' variant="contained" sx={{width: '80%', maxWidth: '300px', marginTop: '20px', marginBottom: '20px'}} onClick={() => submitAnswer()}>Confirm</Button>
  </Stack>
}

export type SortAnswerContainerProps = {
  answerOptions: string[]
  onAnswerQuestion: (answer: string) => void
}

export const SortAnswerContainer = ({answerOptions, onAnswerQuestion}: SortAnswerContainerProps) => {
  const [sortedItems, setSortedItems] = useState([...answerOptions])
  const theme = useTheme()

  // Color constants for sort button styling
  const SORT_BUTTON_COLORS = {
    background: theme.palette.primary.contrastText,      // Light green
    backgroundHover: '#7FDD7F', // Slightly darker green on hover
    text: theme.palette.primary.main,            // Dark green
    disabledBackground: '#E0E0E0', // Gray
    disabledText: '#A0A0A0'     // Light gray
  };

  const moveUp = (index: number) => {
    if (index > 0) {
      const newItems = [...sortedItems]
      const temp = newItems[index]
      newItems[index] = newItems[index - 1]
      newItems[index - 1] = temp
      setSortedItems(newItems)
    }
  }

  const moveDown = (index: number) => {
    if (index < sortedItems.length - 1) {
      const newItems = [...sortedItems]
      const temp = newItems[index]
      newItems[index] = newItems[index + 1]
      newItems[index + 1] = temp
      setSortedItems(newItems)
    }
  }

  const submitAnswer = () => {
    const answerString = sortedItems.join(", ")
    onAnswerQuestion(answerString)
  }

  return <Stack spacing={2} direction="column" justifyContent="center" alignItems="center" useFlexGap
                flexWrap="wrap">
    {sortedItems.map((answer, index) => (
      <Box key={index} sx={{
        display: 'flex',
        alignItems: 'stretch',
        width: '80%',
        maxWidth: '400px',
        gap: 0
      }}>
        <IconButton
          id={`sort-down-${index}`}
          onClick={() => moveDown(index)}
          disabled={index === sortedItems.length - 1}
          sx={{
            backgroundColor: SORT_BUTTON_COLORS.background,
            color: SORT_BUTTON_COLORS.text,
            borderRadius: '4px 0 0 4px',
            padding: '8px',
            minWidth: '48px',
            '&:hover': {
              backgroundColor: SORT_BUTTON_COLORS.backgroundHover
            },
            '&.Mui-disabled': {
              backgroundColor: SORT_BUTTON_COLORS.disabledBackground,
              color: SORT_BUTTON_COLORS.disabledText
            }
          }}
        >
          <ArrowDownwardIcon />
        </IconButton>
        <Button
          variant="contained"
          sx={{ flex: 1, minHeight: '48px', borderRadius: 0 }}
        >
          {answer}
        </Button>
        <IconButton
          id={`sort-up-${index}`}
          onClick={() => moveUp(index)}
          disabled={index === 0}
          sx={{
            backgroundColor: SORT_BUTTON_COLORS.background,
            color: SORT_BUTTON_COLORS.text,
            borderRadius: '0 4px 4px 0',
            padding: '8px',
            minWidth: '48px',
            '&:hover': {
              backgroundColor: SORT_BUTTON_COLORS.backgroundHover
            },
            '&.Mui-disabled': {
              backgroundColor: SORT_BUTTON_COLORS.disabledBackground,
              color: SORT_BUTTON_COLORS.disabledText
            }
          }}
        >
          <ArrowUpwardIcon />
        </IconButton>
      </Box>
    ))}

    <Button id="submitSortAnswer" key='send' variant="contained" sx={{width: '80%', maxWidth: '400px', top: '20px'}} onClick={() => submitAnswer()}>Confirm</Button>
  </Stack>
}

export type QuestionContainerProps = {
  gameQuestion: GameQuestion
  onAnswerQuestion: (answer: string) => void
}

export const QuestionContainer = ({gameQuestion, onAnswerQuestion}: QuestionContainerProps) => {
  const answerOptions = 'answerOptions' in gameQuestion.question ? gameQuestion.question.answerOptions : []

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const answerString: string = new FormData(event.currentTarget).get('answer')!.toString();

    onAnswerQuestion(answerString)
  };


  let answerContainer = null
  if (gameQuestion.question.type === QuestionType.CHOICE) {
    answerContainer = <Stack spacing={2} direction="column" justifyContent="center" alignItems="center" useFlexGap
                             flexWrap="wrap">
      {answerOptions.map((answer, index) =>
        <Button key={index} variant="contained" sx={{width: '80%', maxWidth: '300px'}} onClick={() => onAnswerQuestion(answer)}>{answer}</Button>)}
    </Stack>
  } else if (gameQuestion.question.type === QuestionType.MULTIPLE_CHOICE) {
    answerContainer = <MultipleChoiceAnswerContainer answerOptions={answerOptions} onAnswerQuestion={onAnswerQuestion}/>
  } else if (gameQuestion.question.type === QuestionType.SORT) {
    answerContainer = <SortAnswerContainer answerOptions={answerOptions} onAnswerQuestion={onAnswerQuestion}/>
  } else if (gameQuestion.question.type === QuestionType.FREE_INPUT) {
    answerContainer = <Box component="form" noValidate onSubmit={handleSubmit} sx={{
      my: 4, mx: 4, display: 'flex', flexDirection: 'column', alignItems: 'center',
    }}>
      <TextField margin="normal" required fullWidth id="freeChoiceAnswer" label="Answer" name="answer" autoFocus sx={{margin: 2}}
      />
      <Button id="submitAnswer" type="submit" fullWidth variant="contained" sx={{ml: 2, mr: 2, mb: 2}}>Submit answer</Button>
    </Box>
  } else if (gameQuestion.question.type === QuestionType.ESTIMATE) {
    answerContainer =
      <Box component="form" noValidate onSubmit={handleSubmit} sx={{my: 4, mx: 4, display: 'flex', flexDirection: 'column', alignItems: 'center'}}>
        <TextField margin="normal" required fullWidth id="estimationAnswer" label="Answer" name="answer" autoFocus type="number" sx={{margin: 2}}/>
        <Button id="submitAnswer" type="submit" fullWidth variant="contained" sx={{ml: 2, mr: 2, mb: 2}}>Submit answer</Button>
      </Box>
  }

  return (
    <div style={{width: '100%', maxWidth: 650}}>
      <QuestionPhrasePanel gameQuestion={gameQuestion}/>
      <Countdown
        date={gameQuestion.questionAsked.getTime() + gameQuestion.questionTimeout}
        intervalDelay={0}
        precision={3}
        renderer={p => <QuestionCountdownBar timeLeft={p.total} totalTime={gameQuestion.questionTimeout}/>}
      />
      <br/>
      {answerContainer}
    </div>
  )
}
