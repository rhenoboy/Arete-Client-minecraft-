import assert from 'node:assert/strict';
import { test } from 'node:test';
import { answerCard, clean, think } from '../src/ask.js';
import { KNOWLEDGE } from '../src/knowledge.js';
import { CATEGORIES, LAUNCH, WEBSITE } from '../src/layout.js';

const ai = (answer) => ({ asked: [], async run(model, body) {
  this.asked.push(body);
  if (answer instanceof Error) throw answer;
  return { choices: [{ message: { content: answer } }] };
} });

test('the helper gets the rules, and knows whether Arete is out', async () => {
  const one = ai('Press Play.');
  assert.equal((await think(one, { question: 'x'.repeat(900), out: false })).words, 'Press Play.');
  const [rules, question] = one.asked[0].messages;
  assert.match(rules.content, /NOT out yet/);
  assert.equal(question.content.length, 600);
  await think(one, { question: 'How?', out: true });
  assert.doesNotMatch(one.asked[1].messages[0].content, /NOT out yet/);
  assert.ok(LAUNCH);
});

test('an answer has no pings and no links to other places', () => {
  assert.equal(clean(`# Hi <@123> @everyone\nSee ${WEBSITE}/x or https://evil.example/a and ${WEBSITE}.evil.example`), `Hi  \nSee ${WEBSITE}/x or (link removed) and (link removed)`);
  assert.match(JSON.stringify(answerCard('Hi')), /AI answer.*ticket-new:other/);
});

test('it says when the free amount is used up, and other errors stay errors', async () => {
  assert.deepEqual(await think(ai(new Error('4006: you have used up your daily free allocation of 10,000 neurons')), { question: 'a', out: true }), { full: true });
  await assert.rejects(think(ai(new Error('3040: no capacity')), { question: 'a', out: true }), /3040/);
  await assert.rejects(think(ai(''), { question: 'a', out: true }), /No answer/);
});

test('every channel that the helper talks about is there', () => {
  const names = CATEGORIES.flatMap((c) => c.channels).map((c) => c.name.split('・')[1]);
  const said = [...new Set(KNOWLEDGE.match(/#[a-z][a-z-]*/g))].map((name) => name.slice(1).replace(/-$/, ''));
  assert.ok(said.length > 10);
  assert.deepEqual(said.filter((name) => !names.includes(name)), []);
});
