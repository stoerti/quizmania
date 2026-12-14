package org.quizmania.integration

import io.toolisticon.testing.jgiven.GIVEN
import io.toolisticon.testing.jgiven.THEN
import io.toolisticon.testing.jgiven.WHEN
import org.junit.jupiter.api.Test
import org.quizmania.game.api.GameConfig
import org.quizmania.question.api.QuestionType
import org.quizmania.integration._jgiven.AbstractSpringIntegrationTest

/** High-level game scenarios expressed through the controller-backed JGiven stages. */
class GameITest : AbstractSpringIntegrationTest() {
  @Test
  fun `game can be created`() {
    WHEN
      .`a game is created by user $`(USERNAME)

    THEN
      .`the game can be queried`()
  }

  @Test
  fun `game can be started`() {
    GIVEN
      .`a game is created by user $`(USERNAME)

    WHEN
      .`the game starts`()

    THEN
      .`the game is started`()
  }

  @Test
  fun `collective question closes when every player answered`() {
    GIVEN
      .`a game is created by user $`(USERNAME)
      .`the game starts`()

    WHEN
      .`user $ answers the current question`(USERNAME)

    THEN
      .`the current question is closed`()
  }

  @Test
  fun `multiple players can answer a collective question`() {
    GIVEN
      .`a collective game is created by user $`(USERNAME)
      .`user $ joins the game`(OTHER_USERNAME)
      .`the game starts`()

    WHEN
      .`user $ answers the current question with $`(USERNAME, "9")
      .`user $ answers the current question with $`(OTHER_USERNAME, "7")

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(USERNAME, 10)
      .`user $ receives no points for the current question`(OTHER_USERNAME)
  }

  @Test
  fun `moderator and multiple players can play a game`() {
    GIVEN
      .`a moderated game is created by user $`(MODERATOR)
      .`user $ joins the game`(USERNAME)
      .`user $ joins the game`(OTHER_USERNAME)

    WHEN
      .`the game starts`()
      .`user $ answers the current question`(USERNAME)
      .`user $ answers the current question`(OTHER_USERNAME)

    THEN
      .`the moderator is $`(MODERATOR)
      .`the players are $`(listOf(USERNAME, OTHER_USERNAME))
      .`the current question is closed`()
  }

  @Test
  fun `collective question auto-closes when no player answers`() {
    GIVEN
      .`a collective game is created by user $`(USERNAME)
      .`user $ joins the game`(OTHER_USERNAME)

    WHEN
      .`the game starts`()

    THEN
      .`the current question is closed`()
      .`the current question has no answers`()
  }

  @Test
  fun `buzzer question closes after a correct answer`() {
    GIVEN
      .`a buzzer game is created by moderator $`(MODERATOR)
      .`user $ joins the game`(USERNAME)
      .`user $ joins the game`(OTHER_USERNAME)
      .`the game starts`()

    WHEN
      .`user $ buzzes the current question`(USERNAME)

    THEN
      .`the buzzer is won by $`(USERNAME)

    WHEN
      .`the moderator marks the buzzer answer as $`(true)

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(USERNAME, 20)
  }

  @Test
  fun `second buzzer player can answer after the first player is wrong`() {
    GIVEN
      .`a buzzer game is created by moderator $`(MODERATOR)
      .`user $ joins the game`(USERNAME)
      .`user $ joins the game`(OTHER_USERNAME)
      .`the game starts`()

    WHEN
      .`users $ then $ buzz the current question`(USERNAME, OTHER_USERNAME)

    THEN
      .`the buzzer is won by $`(USERNAME)

    WHEN
      .`the moderator marks the buzzer answer as $`(false)

    THEN
      .`the buzzer is won by $`(OTHER_USERNAME)

    WHEN
      .`the moderator marks the buzzer answer as $`(true)

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(USERNAME, -10)
      .`user $ receives $ points for the current question`(OTHER_USERNAME, 20)
  }

  @Test
  fun `multiple choice awards points for correct selections and deducts for incorrect selections`() {
    GIVEN
      .`a game is created`(USERNAME, GameConfig(maxPlayers = 2, questionSetId = "e2e_multiple_choice"))
      .`user $ joins the game`(OTHER_USERNAME)
      .`the game starts`()

    THEN
      .`the current question is $ with correct answers $`(QuestionType.MULTIPLE_CHOICE, listOf("3", "7"))

    WHEN
      .`user $ answers the current question with $`(USERNAME, "7, 3")
      .`user $ answers the current question with $`(OTHER_USERNAME, "3, 9")

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(USERNAME, 10)
      .`user $ receives $ points for the current question`(OTHER_USERNAME, 0)
  }

  @Test
  fun `estimates are scored by distance from the correct answer`() {
    GIVEN
      .`a game is created`(USERNAME, GameConfig(maxPlayers = 2, questionSetId = "e2e_estimate"))
      .`user $ joins the game`(OTHER_USERNAME)
      .`the game starts`()

    THEN
      .`the current question is $ with correct answers $`(QuestionType.ESTIMATE, listOf("954"))

    WHEN
      .`user $ answers the current question with $`(USERNAME, "1000")
      .`user $ answers the current question with $`(OTHER_USERNAME, "940")

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(OTHER_USERNAME, 20)
      .`user $ receives $ points for the current question`(USERNAME, 10)
  }

  @Test
  fun `sorting question can be answered`() {
    GIVEN
      .`a sorting game is created by user $`(USERNAME)
      .`the game starts`()

    THEN
      .`the current question is a sorting question`()

    WHEN
      .`user $ answers the current question with $`(USERNAME, SORTING_ANSWER)

    THEN
      .`the current question records answer $`(SORTING_ANSWER)
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(USERNAME, 15)
  }

  @Test
  fun `round robin question follows the issue example`() {
    GIVEN
      .`a round robin game is created by moderator $`(MODERATOR)
      .`user $ joins the game`(MAX)
      .`user $ joins the game`(PAUL)
      .`user $ joins the game`(JOHN)
      .`the game starts`()
      .`the moderator starts round robin in order $`(listOf(MAX, PAUL, JOHN))

    WHEN
      .`the moderator accepts round robin answer $`("Deutschland")
      .`the moderator accepts round robin answer $`("Frankreich")
      .`the moderator accepts round robin answer $`("Spanien")
      .`the moderator accepts round robin answer $`("Niederlande")
      .`the moderator eliminates the current round robin player`()
      .`the moderator accepts round robin answer $`("Belgien")
      .`the moderator accepts round robin answer $`("Österreich")
      .`the moderator eliminates the current round robin player`()

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(MAX, 25)
      .`user $ receives $ points for the current question`(JOHN, 10)
      .`user $ receives $ points for the current question`(PAUL, 5)
  }

  @Test
  fun `last round robin player must answer until taking the lead`() {
    GIVEN
      .`a round robin game is created by moderator $`(MODERATOR)
      .`user $ joins the game`(MAX)
      .`user $ joins the game`(PAUL)
      .`user $ joins the game`(JOHN)
      .`the game starts`()
      .`the moderator starts round robin in order $`(listOf(MAX, PAUL, JOHN))

    WHEN
      .`the moderator accepts round robin answer $`("Deutschland")
      .`the moderator accepts round robin answer $`("Frankreich")
      .`the moderator accepts round robin answer $`("Spanien")
      .`the moderator accepts round robin answer $`("Österreich")
      .`the moderator accepts round robin answer $`("Belgien")
      .`the moderator accepts round robin answer $`("Italien")
      .`the moderator eliminates the current round robin player`()
      .`the moderator eliminates the current round robin player`()

    THEN
      .`the current question is still open`()

    WHEN
      .`the moderator accepts round robin answer $`("Niederlande")

    THEN
      .`the current question is closed`()
      .`user $ receives $ points for the current question`(JOHN, 25)
      .`user $ receives $ points for the current question`(MAX, 10)
      .`user $ receives $ points for the current question`(PAUL, 10)
  }

  @Test
  fun `round robin closes without a bonus when the last contender leaves`() {
    GIVEN
      .`a round robin game is created by moderator $`(MODERATOR)
      .`user $ joins the game`(MAX)
      .`user $ joins the game`(PAUL)
      .`user $ joins the game`(JOHN)
      .`the game starts`()
      .`the moderator starts round robin in order $`(listOf(MAX, PAUL, JOHN))

    WHEN
      .`the moderator eliminates the current round robin player`()
      .`the moderator eliminates the current round robin player`()
      .`user $ leaves the game`(JOHN)

    THEN
      .`the current question is closed`()
      .`user $ receives no points for the current question`(MAX)
      .`user $ receives no points for the current question`(PAUL)
  }

  companion object {
    private const val USERNAME = "test-user"
    private const val OTHER_USERNAME = "other-test-user"
    private const val MODERATOR = "test-moderator"
    private const val SORTING_ANSWER = "Mercury, Venus, Earth, Mars"
    private const val MAX = "Max"
    private const val PAUL = "Paul"
    private const val JOHN = "John"
  }
}
