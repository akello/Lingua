export function parseVocabulary(text) {
  const lessons = new Map();
  for (const line of text.split(/\r?\n/)) {
    if (!line.trim() || line.startsWith("#")) continue;
    const [lesson, en, ru, ...extra] = line.split("\t").map(field => field.trim());
    if (!/^(?:[1-9]\d*\.)?[1-9]\d*\.[1-9]\d*$/.test(lesson) || !en || !ru || extra.length) {
      throw new Error("Некорректная строка словаря");
    }
    if (!lessons.has(lesson)) lessons.set(lesson, []);
    const words = lessons.get(lesson);
    words.push({ id: words.length, en, ru });
  }
  if (!lessons.size) throw new Error("В словаре нет уроков");
  return lessons;
}

export function emptyProgress() {
  return { version: 1, stars: 0, lesson: null, lessons: {} };
}

export function readProgress(value) {
  try {
    const parsed = JSON.parse(value);
    if (parsed?.version === 1 && Number.isInteger(parsed.stars) && parsed.stars >= 0 &&
        parsed.lessons && typeof parsed.lessons === "object" && !Array.isArray(parsed.lessons)) {
      return parsed;
    }
  } catch { /* A malformed local record starts a new session. */ }
  return emptyProgress();
}

export function lessonStats(progress, lesson) {
  const saved = Object.hasOwn(progress.lessons, lesson) ? progress.lessons[lesson] : null;
  return {
    seen: Array.isArray(saved?.seen) ? saved.seen : [],
    completed: Number.isInteger(saved?.completed) ? saved.completed : 0,
    queue: Array.isArray(saved?.queue) ? saved.queue : [],
    round: saved?.round ?? null,
    writingRound: saved?.writingRound ?? null,
    writingQueue: Array.isArray(saved?.writingQueue) ? saved.writingQueue : [],
  };
}

function shuffled(items, random) {
  const copy = [...items];
  for (let end = copy.length - 1; end > 0; end--) {
    const index = Math.floor(random() * (end + 1));
    [copy[end], copy[index]] = [copy[index], copy[end]];
  }
  return copy;
}

export function startRound(progress, lesson, words, random = Math.random, mode = "matching") {
  const stats = lessonStats(progress, lesson);
  const queueKey = mode === "writing" ? "writingQueue" : "queue";
  const roundKey = mode === "writing" ? "writingRound" : "round";
  const waiting = stats[queueKey].filter(id => words[id]);
  const queue = waiting.length < 8
    ? [...waiting, ...shuffled(words.filter(word => !waiting.includes(word.id)).map(word => word.id), random)]
    : waiting;
  const selected = [];
  const remaining = [];
  const english = new Set();
  const russian = new Set();
  for (const id of queue) {
    const en = words[id].en.toLowerCase();
    const ru = words[id].ru.toLowerCase();
    if (selected.length === 8 || english.has(en) || russian.has(ru)) {
      remaining.push(id);
      continue;
    }
    selected.push(id);
    english.add(en);
    russian.add(ru);
  }
  const round = {
    left: shuffled(selected, random), right: shuffled(selected, random),
    matched: [], mistakes: 0, streak: 0, bonus: 0,
  };
  progress.lessons[lesson] = { ...stats, [queueKey]: remaining, [roundKey]: round };
  return round;
}

export function answerPair(progress, lesson, left, right, mode = "matching") {
  const stats = lessonStats(progress, lesson);
  const round = mode === "writing" ? stats.writingRound : stats.round;
  if (!round || !round.left.includes(left) || !round.right.includes(right) ||
      round.matched.includes(left) || round.matched.includes(right) ||
      (round.skipped ?? []).includes(left) || (round.skipped ?? []).includes(right)) return null;
  if (left !== right) {
    round.mistakes++;
    round.streak = 0;
    progress.stars = Math.max(0, progress.stars - 3);
    return { correct: false };
  }
  round.matched.push(left);
  round.streak++;
  const earned = round.streak >= 3 ? 15 : 10;
  progress.stars += earned;
  progress.lessons[lesson] = stats;
  if (!stats.seen.includes(left)) stats.seen.push(left);
  const complete = isRoundComplete(round);
  if (complete) {
    stats.completed++;
    if (!round.mistakes && !(round.skipped ?? []).length) {
      round.bonus = 20;
      progress.stars += round.bonus;
    }
  }
  return { correct: true, earned, complete, bonus: round.bonus };
}


export function isWrittenAnswerCorrect(answer, expected) {
  const normalize = text => text.toLowerCase().replace(/[’‘]/g, "'")
    .replace(/[^\p{L}\p{N}'\s-]/gu, " ").trim().replace(/\s+/g, " ");
  const actual = normalize(answer);
  const separators = /[.!?]/.test(expected) ? /[;/]/ : /[,;/]/;
  return actual.length > 0 && [expected, ...expected.split(separators)]
    .some(variant => normalize(variant) === actual);
}

export function answerWritten(progress, lesson, answer, words) {
  const round = lessonStats(progress, lesson).writingRound;
  const id = round?.left.find(candidate => !round.matched.includes(candidate) && !(round.skipped ?? []).includes(candidate));
  if (id === undefined || !answer.trim() || round.feedback != null) return null;
  const correct = isWrittenAnswerCorrect(answer, words[id].en);
  let result;
  if (correct) {
    result = answerPair(progress, lesson, id, id, "writing");
  } else {
    round.mistakes++;
    round.streak = 0;
    progress.stars = Math.max(0, progress.stars - 3);
    result = { correct: false };
  }
  round.feedback = correct;
  round.answer = answer;
  round.promptId = id;
  return result;
}

export function isRoundComplete(round) {
  return round.matched.length + (round.skipped ?? []).length === round.left.length;
}

export function skipWritten(progress, lesson) {
  const stats = lessonStats(progress, lesson);
  const round = stats.writingRound;
  if (!round || round.feedback === true || isRoundComplete(round)) return false;
  const id = round.left.find(candidate => !round.matched.includes(candidate) && !(round.skipped ?? []).includes(candidate));
  if (id === undefined) return false;
  round.skipped = [...(round.skipped ?? []), id];
  round.answer = "";
  round.feedback = null;
  round.promptId = null;
  round.streak = 0;
  if (!stats.writingQueue.includes(id)) stats.writingQueue.unshift(id);
  if (isRoundComplete(round)) stats.completed++;
  progress.lessons[lesson] = stats;
  return true;
}

export function lessonTitle(number) {
  const parts = number.split(".");
  return parts.length === 3 ? `Урок ${parts[1]}.${parts[2]} · ${parts[0]} семестр` : `Урок ${number}`;
}

export function lessonTabTitle(number) {
  const parts = number.split(".");
  return parts.length === 3 ? `${parts[0]} сем. · ${parts[1]}.${parts[2]}` : lessonTitle(number);
}
