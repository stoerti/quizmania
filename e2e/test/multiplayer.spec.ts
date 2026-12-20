import {setTimeout as delay} from 'node:timers/promises';
import {expect, test, type Browser, type BrowserContext, type Page} from '@playwright/test';
import {GameClient} from './game-client';

type MultiplayerGame = {
  moderator: GameClient;
  alice: GameClient;
  bob: GameClient;
  contexts: BrowserContext[];
};

async function createMultiplayerGame(
  browser: Browser,
  questionSetId: string,
  testName: string,
): Promise<MultiplayerGame> {
  const contexts = await Promise.all([
    browser.newContext(),
    browser.newContext(),
    browser.newContext(),
  ]);
  const [moderatorPage, alicePage, bobPage] = await Promise.all(contexts.map(context => context.newPage()));

  const moderator = new GameClient(moderatorPage);
  const alice = new GameClient(alicePage);
  const bob = new GameClient(bobPage);
  const suffix = `${Date.now()}-${Math.floor(Math.random() * 10_000)}`;
  const gameName = `${testName} ${suffix}`;

  await moderator.login(`Moderator ${suffix}`);
  await moderator.createModeratedGame(gameName, questionSetId);

  await alice.login(`Alice ${suffix}`);
  await alice.joinGame(gameName);
  await bob.login(`Bob ${suffix}`);
  await bob.joinGame(gameName);

  await expect(moderatorPage.getByText(`Alice ${suffix}`, {exact: true})).toBeVisible();
  await expect(moderatorPage.getByText(`Bob ${suffix}`, {exact: true})).toBeVisible();

  return {moderator, alice, bob, contexts};
}

async function closeContexts(contexts: BrowserContext[]) {
  await Promise.all(contexts.map(context => context.close()));
}

async function startGame(page: Page): Promise<boolean> {
  const startButton = page.locator('#startGame');
  if (process.env.QUIZMANIA_UAT !== 'true') {
    await startButton.click();
    return true;
  }

  await expect(startButton).toBeVisible();
  await expect(startButton).toBeEnabled();
  await page.bringToFront();

  const inspectionTimeMs = 60 * 60 * 1000;
  test.setTimeout(test.info().timeout + inspectionTimeMs);
  console.log('UAT ready. Click Start Game in the moderator window to play. The session closes after one hour or Ctrl+C.');
  await delay(inspectionTimeMs);
  return false;
}

async function expectQuestionPoints(game: MultiplayerGame, alicePoints: number, bobPoints: number) {
  const {page} = game.moderator;
  await expect(page.locator('#nextQuestion')).toBeVisible();
  const aliceRow = page.getByRole('row').filter({has: page.getByRole('cell', {name: /^Alice /})});
  const bobRow = page.getByRole('row').filter({has: page.getByRole('cell', {name: /^Bob /})});
  await expect(aliceRow.getByRole('cell', {name: `+${alicePoints}`, exact: true})).toBeVisible();
  await expect(bobRow.getByRole('cell', {name: `+${bobPoints}`, exact: true})).toBeVisible();
}

test.describe('moderated multiplayer games', () => {
  test('multiple choice scores correct and incorrect selections', {tag: '@scenario-multiplechoice'}, async ({browser}) => {
    const game = await createMultiplayerGame(browser, 'e2e_multiple_choice', 'Multiple Choice E2E');

    try {
      if (!await startGame(game.moderator.page)) return;
      await expect(game.alice.page.getByText('What of these is a prime number?', {exact: true})).toBeVisible();

      await game.alice.answerMultipleChoice(['3', '7']);
      await game.bob.answerMultipleChoice(['9', '3']);

      await expectQuestionPoints(game, 10, 0);
      await expect(game.moderator.page.getByText('3, 7', {exact: true})).toBeVisible();
    } finally {
      await closeContexts(game.contexts);
    }
  });

  test('free input accepts a normalized answer after moderator review', {tag: '@scenario-freeinput'}, async ({browser}) => {
    const game = await createMultiplayerGame(browser, 'e2e_free_input', 'Free Input E2E');

    try {
      if (!await startGame(game.moderator.page)) return;
      await expect(game.alice.page.getByText('Wo findet das originale Oktoberfest statt?', {exact: true})).toBeVisible();

      await game.alice.page.locator('#freeChoiceAnswer').fill('Muenchen');
      await game.alice.page.locator('#submitAnswer').click();
      await game.bob.page.locator('#freeChoiceAnswer').fill('Berlin');
      await game.bob.page.locator('#submitAnswer').click();

      await game.moderator.page.locator('#rateQuestion').click();
      await expectQuestionPoints(game, 10, 0);
      await expect(game.moderator.page.getByText('München', {exact: true})).toBeVisible();
    } finally {
      await closeContexts(game.contexts);
    }
  });

  test('estimate awards more points to the closer guess', {tag: '@scenario-estimate'}, async ({browser}) => {
    const game = await createMultiplayerGame(browser, 'e2e_estimate', 'Estimate E2E');

    try {
      if (!await startGame(game.moderator.page)) return;
      await expect(game.alice.page.getByText('Wie viele Tore fielen in der Bundesligasaison 2021/22?', {exact: true})).toBeVisible();

      await game.alice.page.getByRole('spinbutton', {name: 'Answer'}).fill('1000');
      await game.alice.page.locator('#submitAnswer').click();
      await game.bob.page.getByRole('spinbutton', {name: 'Answer'}).fill('940');
      await game.bob.page.locator('#submitAnswer').click();

      await expectQuestionPoints(game, 10, 20);
      await expect(game.moderator.page.getByText('954', {exact: true})).toBeVisible();
    } finally {
      await closeContexts(game.contexts);
    }
  });

  test('sort scores a perfect order and an order with one swap', {tag: '@scenario-sort'}, async ({browser}) => {
    const game = await createMultiplayerGame(browser, 'test_sort_e2e', 'Sort E2E');

    try {
      if (!await startGame(game.moderator.page)) return;
      await expect(game.alice.page.getByText('Sort these planets by their distance from the Sun (closest to farthest)', {exact: true})).toBeVisible();

      // Initial order is Earth, Mars, Mercury, Venus.
      await game.alice.answerSort([1, 2, 0, 1]); // Mercury, Venus, Earth, Mars
      await game.bob.answerSort([1, 2, 0]); // Mercury, Earth, Venus, Mars

      await expectQuestionPoints(game, 15, 6);
      await expect(game.moderator.page.getByText('Mercury, Venus, Earth, Mars', {exact: true})).toBeVisible();
    } finally {
      await closeContexts(game.contexts);
    }
  });

  test('round robin follows the issue example', {tag: '@scenario-roundrobin'}, async ({browser}) => {
    const contexts = await Promise.all([
      browser.newContext({viewport: {width: 390, height: 844}}),
      browser.newContext(), browser.newContext(), browser.newContext(),
      browser.newContext({viewport: {width: 1280, height: 720}}),
      browser.newContext(),
    ]);
    const pages = await Promise.all(contexts.map(context => context.newPage()));
    const [moderator, max, paul, john, spectator, leaver] = pages.map(page => new GameClient(page));
    const suffix = `${Date.now()}-${Math.floor(Math.random() * 10_000)}`;
    const gameName = `Reihum E2E ${suffix}`;

    try {
      await moderator.login(`Moderator ${suffix}`);
      await moderator.createModeratedGame(gameName, 'e2e_round_robin');
      await max.login('Max');
      await max.joinGame(gameName);
      await paul.login('Paul');
      await paul.joinGame(gameName);
      await john.login('John');
      await john.joinGame(gameName);
      await leaver.login('Leaver');
      await leaver.joinGame(gameName);
      await spectator.login(`Spectator ${suffix}`);
      const spectatorGameRow = spectator.page.getByRole('row').filter({hasText: gameName});
      await spectatorGameRow.locator('button[name="spectator"]').click();

      if (!await startGame(moderator.page)) return;
      await expect(moderator.page.getByText('Nenne einen Mitgliedstaat der Europäischen Union', {exact: true})).toBeVisible();
      await leaver.page.getByRole('button', {name: 'Leave game'}).click();
      await leaver.page.getByRole('dialog').getByRole('button', {name: 'Leave game'}).click();
      await expect(moderator.page.getByText('Leaver', {exact: true})).not.toBeVisible();

      let markInitialAnswersRequested!: () => void;
      let releaseInitialAnswers!: () => void;
      const initialAnswersRequested = new Promise<void>(resolve => { markInitialAnswersRequested = resolve; });
      const releaseInitialAnswersResponse = new Promise<void>(resolve => { releaseInitialAnswers = resolve; });
      let delayFirstEmptySearch = true;
      await moderator.page.route('**/round-robin/answers*', async route => {
        const query = new URL(route.request().url()).searchParams.get('q');
        if (query === '' && delayFirstEmptySearch) {
          delayFirstEmptySearch = false;
          markInitialAnswersRequested();
          await releaseInitialAnswersResponse;
        }
        await route.continue();
      });
      await moderator.page.locator('#startRoundRobin').click();
      await expect(moderator.page.locator('#roundRobinCurrentPlayer')).toHaveText('Max');
      await expect(moderator.page.getByText('Next: Paul', {exact: true})).toBeVisible();
      await expect(spectator.page.locator('#roundRobinCurrentPlayer')).toHaveText('Max');
      await expect(spectator.page.getByText('Next: Paul', {exact: true})).toBeVisible();
      await expect(john.page.getByText('Current player: Max', {exact: true})).toBeVisible();
      await expect(john.page.getByText('your turn in 2', {exact: true})).toBeVisible();
      await expect(max.page.locator('#roundRobinPlayerStatus')).toHaveText('Still in the game');
      await expect(max.page.getByText('your turn in')).toHaveCount(0);
      await initialAnswersRequested;
      const answerInput = moderator.page.getByRole('combobox', {name: 'Correct answer'});
      const acceptAnswerButton = moderator.page.locator('#acceptRoundRobinAnswer');
      const noAnswerButton = moderator.page.locator('#eliminateRoundRobinPlayer');
      await expect(answerInput).toBeFocused();
      await expect(acceptAnswerButton).toBeDisabled();
      const [acceptBox, noAnswerBox] = await Promise.all([
        acceptAnswerButton.boundingBox(),
        noAnswerButton.boundingBox(),
      ]);
      expect(acceptBox).not.toBeNull();
      expect(noAnswerBox).not.toBeNull();
      expect(acceptBox!.width / (acceptBox!.width + noAnswerBox!.width)).toBeCloseTo(0.7, 1);
      await answerInput.fill('Spanien');
      await expect(moderator.page.getByRole('option', {name: 'Spanien', exact: true})).toBeVisible();
      const initialAnswersResponse = moderator.page.waitForResponse(response => {
        const url = new URL(response.url());
        return url.pathname.endsWith('/round-robin/answers') && url.searchParams.get('q') === '';
      });
      releaseInitialAnswers();
      await initialAnswersResponse;
      await expect(moderator.page.getByRole('option', {name: 'Spanien', exact: true})).toBeVisible();

      await answerInput.fill('Deutsch');
      await expect(moderator.page.getByRole('option', {name: 'Deutschland', exact: true})).toBeVisible();
      await answerInput.press('ArrowDown');
      await answerInput.press('Enter');
      await expect(acceptAnswerButton).toBeEnabled();
      await expect(answerInput).toBeFocused();
      await answerInput.press('Enter');
      await expect(moderator.page.locator('#roundRobinCurrentPlayer')).toHaveText('Paul');
      await expect(john.page.getByText('Current player: Paul', {exact: true})).toBeVisible();
      await expect(john.page.getByText('your turn in 1', {exact: true})).toBeVisible();
      await expect(answerInput).toBeFocused();

      const accept = async (answer: string, nextPlayer: string) => {
        await answerInput.fill(answer);
        await moderator.page.getByRole('option', {name: answer, exact: true}).click();
        await expect(acceptAnswerButton).toBeEnabled();
        await moderator.page.locator('#acceptRoundRobinAnswer').click();
        await expect(moderator.page.locator('#roundRobinCurrentPlayer')).toHaveText(nextPlayer);
        await expect(answerInput).toBeFocused();
      };

      await accept('Frankreich', 'John');
      await expect(spectator.page.getByText('Next: Max', {exact: true})).toBeVisible();
      await accept('Spanien', 'Max');
      await expect(moderator.page.getByText('Next: Paul', {exact: true})).toBeVisible();
      await expect(spectator.page.getByText('Next: Paul', {exact: true})).toBeVisible();
      await expect(john.page.getByText('your turn in 2', {exact: true})).toBeVisible();
      await accept('Niederlande', 'Paul');
      await moderator.page.locator('#eliminateRoundRobinPlayer').click();
      await expect(moderator.page.locator('#roundRobinCurrentPlayer')).toHaveText('John');
      await expect(moderator.page.getByText('Next: Max', {exact: true})).toBeVisible();
      await expect(answerInput).toBeFocused();
      await expect(paul.page.locator('#roundRobinPlayerStatus')).toHaveText('Ruled out');
      await expect(paul.page.getByText('your turn in')).toHaveCount(0);
      const secondAnswerRow = spectator.page.getByRole('row').filter({hasText: 'Niederlande'});
      await expect(secondAnswerRow.getByLabel('Paul eliminated')).toBeVisible();
      await accept('Belgien', 'Max');
      await accept('Österreich', 'John');
      await moderator.page.locator('#eliminateRoundRobinPlayer').click();

      await expect(moderator.page.locator('#nextQuestion')).toBeVisible();
      await expect(moderator.page.getByText(/^Next:/)).toHaveCount(0);
      await expect(moderator.page.getByRole('row').filter({hasText: 'Max'})).toContainText('25');
      await expect(moderator.page.getByRole('row').filter({hasText: 'John'})).toContainText('10');
      await expect(moderator.page.getByRole('row').filter({hasText: 'Paul'})).toContainText('5');
      const maxResult = moderator.page.getByRole('row').filter({hasText: 'Max'});
      await expect(maxResult.getByRole('cell', {name: '3', exact: true})).toBeVisible();
      await expect(maxResult.getByLabel('Last surviving player')).toBeVisible();
    } finally {
      await closeContexts(contexts);
    }
  });

  test('collective questions close after everyone answers and after the deadline', {tag: '@scenario-collective'}, async ({browser}) => {
    const game = await createMultiplayerGame(browser, 'e2e_collective', 'Collective E2E');

    try {
      if (!await startGame(game.moderator.page)) return;

      await expect(game.alice.page.getByText('How many Nazgul are there?', {exact: true})).toBeVisible();
      await game.alice.answerChoice('9');
      await expect(game.alice.page.getByText('1 of 2 players answered', {exact: true})).toBeVisible();

      // Rebuild from DCB history, then resume live delivery without duplicating the answer.
      await game.alice.page.reload();
      await expect(game.alice.page.getByText('1 of 2 players answered', {exact: true})).toBeVisible();

      await game.bob.answerChoice('7');
      await expect(game.moderator.page.locator('#nextQuestion')).toBeVisible();

      await game.moderator.page.locator('#nextQuestion').click();
      await expect(game.moderator.page.getByText('Wie heißt die Hauptstadt von Deutschland?', {exact: true})).toBeVisible();
      await expect(game.moderator.page.locator('#closeQuestion')).toBeVisible();

      // Nobody answers question two. Its three-second in-memory timer must close and score it.
      await expect(game.moderator.page.locator('#nextQuestion')).toBeVisible({timeout: 6_000});
      await game.moderator.page.locator('#nextQuestion').click();

      await expect(game.moderator.page.getByText('Results', {exact: false})).toBeVisible();
    } finally {
      await closeContexts(game.contexts);
    }
  });

  test('buzzer questions cover a sole winner, reopening, and a queued second winner', {tag: '@scenario-buzzer'}, async ({browser}) => {
    const game = await createMultiplayerGame(browser, 'e2e_buzzer', 'Buzzer E2E');

    try {
      if (!await startGame(game.moderator.page)) return;

      // Question 1: Alice is the only player to buzz and wins.
      await expect(game.alice.page.getByText('Was ist der größte Planet des Sonnensystems?', {exact: true})).toBeVisible();
      await game.alice.buzz();
      await expect(game.moderator.page.locator('#buzzWinner')).toContainText('Alice', {timeout: 2_000});
      await expect(game.alice.page.locator('#buzzer')).toHaveText('ANSWER QUESTION');
      await game.moderator.page.locator('#acceptAnswer').click();
      await expect(game.moderator.page.locator('#nextQuestion')).toBeVisible();
      await game.moderator.page.locator('#nextQuestion').click();

      // Question 2: Alice is wrong, the buzzer reopens, and Bob then wins.
      await expect(game.bob.page.getByText('Wo wurde die Currywurst erfunden?', {exact: true})).toBeVisible();
      await game.alice.buzz();
      await expect(game.moderator.page.locator('#buzzWinner')).toContainText('Alice', {timeout: 2_000});
      await game.moderator.page.locator('#rejectAnswer').click();
      await expect(game.bob.page.locator('#buzzer')).toHaveText('HIT THE BUZZER');
      await game.bob.buzz();
      await expect(game.moderator.page.locator('#buzzWinner')).toContainText('Bob', {timeout: 2_000});
      await game.moderator.page.locator('#acceptAnswer').click();
      await expect(game.moderator.page.locator('#nextQuestion')).toBeVisible();
      await game.moderator.page.locator('#nextQuestion').click();

      // Question 3: both buzz inside the 500 ms window. Alice is first; after rejection Bob is promoted.
      await expect(game.alice.page.getByText('An welchem Fluss liegt Hamburg?', {exact: true})).toBeVisible();
      await game.alice.buzz();
      await game.alice.page.waitForTimeout(100);
      await game.bob.buzz();
      await expect(game.moderator.page.locator('#buzzWinner')).toContainText('Alice', {timeout: 2_000});
      await game.moderator.page.locator('#rejectAnswer').click();
      await expect(game.moderator.page.locator('#buzzWinner')).toContainText('Bob');
      await expect(game.bob.page.locator('#buzzer')).toHaveText('ANSWER QUESTION');
      await game.moderator.page.locator('#acceptAnswer').click();
      await expect(game.moderator.page.locator('#nextQuestion')).toBeVisible();
      await game.moderator.page.locator('#nextQuestion').click();

      await expect(game.moderator.page.getByText('Results', {exact: false})).toBeVisible();
    } finally {
      await closeContexts(game.contexts);
    }
  });
});
