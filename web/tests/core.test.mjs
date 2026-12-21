import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseVocabulary, lessonTitle, lessonTabTitle, emptyProgress, startRound, answerPair, answerWritten, lessonStats, skipWritten, isRoundComplete, isWrittenAnswerCorrect } from '../dist/core.js';
const vocabulary = readFileSync(new URL('../dist/vocabulary.tsv', import.meta.url), 'utf8');
const lessons = parseVocabulary(vocabulary);

test('semester IDs preserve legacy lessons and separate 14 new lessons', () => {
  assert.equal(lessons.size, 23);
  assert.equal([...lessons.values()].flat().length, 470);
  assert.deepEqual([...lessons.keys()].slice(0,9), ['9.2','10.1','10.2','11.1','11.2','12.1','12.2','13.1','13.2']);
  assert.deepEqual([...lessons.keys()].slice(9), Array.from({length:7},(_,i)=>[`2.${i+1}.1`,`2.${i+1}.2`]).flat());
  assert.equal(lessonTitle('9.2'), 'Урок 9.2');
  assert.equal(lessonTitle('2.1.1'), 'Урок 1.1 · 2 семестр');
  assert.equal(lessonTabTitle('2.1.1'), '2 сем. · 1.1');
  assert.throws(()=>parseVocabulary('0.1.1\tcat\tкот'));
  assert.throws(()=>parseVocabulary('2.1.1.1\tcat\tкот'));
});

test('both games complete with every lesson including repeated spellings and full phrases', () => {
  for (const [number, words] of lessons) {
    const progress = emptyProgress();
    startRound(progress, number, words, ()=>0.5);
    const round = lessonStats(progress, number).round;
    for (const id of round.left) assert.equal(answerPair(progress,number,id,id).correct,true);
    assert.equal(isRoundComplete(round),true,number);
    assert.ok(progress.stars>0);
    startRound(progress, number, words, ()=>0.5,'writing');
    const written=lessonStats(progress,number).writingRound;
    for (const id of written.left) {
      assert.equal(answerWritten(progress,number,words[id].en,words).correct,true,`${number}: ${words[id].en}`);
      written.feedback=null;
    }
    assert.equal(isRoundComplete(written),true,number);
    assert.equal(emptyProgress().stars,0);
  }
});

test('skip finishes a lesson round, awards no stars and queues skipped words again', () => {
  const progress=emptyProgress();
  const words=lessons.get('2.7.2');
  startRound(progress,'2.7.2',words,()=>0.5,'writing');
  const round=lessonStats(progress,'2.7.2').writingRound;
  const skipped=[...round.left];
  for (const id of skipped) assert.equal(skipWritten(progress,'2.7.2'),true);
  assert.equal(isRoundComplete(round),true);
  assert.equal(progress.stars,0);
  const next=startRound(progress,'2.7.2',words,()=>0.5,'writing');
  assert.deepEqual([...next.left].sort((a,b)=>a-b),skipped.sort((a,b)=>a-b));
});

test('punctuated expressions require full answers while spelling alternatives work', () => {
  assert.equal(isWrittenAnswerCorrect('Please tell me Ned','Please, tell me, Ned.'),true);
  assert.equal(isWrittenAnswerCorrect('Please','Please, tell me, Ned.'),false);
  assert.equal(isWrittenAnswerCorrect('sir',"That's enough, sir!"),false);
  assert.equal(isWrittenAnswerCorrect('Mummy','Mum, Mummy'),true);
  assert.equal(isWrittenAnswerCorrect('knock on the door','knock at the door, knock on the door'),true);
});
