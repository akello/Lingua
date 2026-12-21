import { lessonTabTitle, lessonTitle, skipWritten, isRoundComplete, answerWritten, answerPair, lessonStats, parseVocabulary, emptyProgress, startRound } from "./core.js?v=semester2-v1";

const main = document.querySelector("#main");
const score = document.querySelector("#score");
const announcement = document.querySelector("#announcement");
// Each page opening starts a private training session for the current learner.
const progress = emptyProgress();
try {
  localStorage.removeItem("lingua.lessons.progress.v1");
} catch { /* Training also works when browser storage is unavailable. */ }

let lessons;
let lesson;
let playing = false;
let gameMode = "matching";
let selected = { left: null, right: null };
let wrong = false;
let feedback = "";
let resetFeedback;
let utterance;

const entities = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" };
const escapeHtml = value => String(value).replace(/[&<>"']/g, character => entities[character]);
const speaker = '<span class="speaker" aria-hidden="true"><i></i></span>';

function announce(message) {
  announcement.textContent = message;
}

function speak(text) {
  if (!("speechSynthesis" in window) || !("SpeechSynthesisUtterance" in window)) {
    reportVoiceError();
    return;
  }
  const engine = window.speechSynthesis;
  const entry = new SpeechSynthesisUtterance(text);
  const voices = engine.getVoices().filter(voice => /^en(?:[-_]|$)/i.test(voice.lang));
  const voice = voices.find(item => item.localService && /^en[-_]us$/i.test(item.lang))
    ?? voices.find(item => item.localService) ?? voices[0];
  entry.lang = voice?.lang ?? "en-US";
  if (voice) entry.voice = voice;
  entry.rate = 0.84;
  entry.onerror = event => {
    if (utterance === entry && event.error !== "interrupted" && event.error !== "canceled") {
      reportVoiceError();
    }
  };
  utterance = entry;
  try {
    engine.cancel();
    engine.speak(entry);
    const visibleError = document.querySelector("#voice-error");
    if (visibleError) visibleError.hidden = true;
  } catch {
    reportVoiceError();
  }
}

function reportVoiceError() {
  const message = "Озвучка недоступна. Проверь, установлен ли английский голос на устройстве.";
  const output = document.querySelector("#voice-error");
  if (output) {
    output.textContent = message;
    output.hidden = false;
  }
  announce(message);
}

function savedRound(number, mode = "matching") {
  const stats = lessonStats(progress, number);
  const round = mode === "writing" ? stats.writingRound : stats.round;
  if (!Array.isArray(round?.left) || !Array.isArray(round.right) || !Array.isArray(round.matched)
      || !round.left.length || round.left.length !== round.right.length
      || !round.left.every(id => lessons.get(number)[id] && round.right.includes(id))
      || !round.matched.every(id => round.left.includes(id))) return null;
  return round;
}

function renderScore() {
  score.querySelector("strong").textContent = progress.stars;
  score.setAttribute("aria-label", `Звёзды: ${progress.stars}`);
}

function seenCount(number) {
  return new Set(lessonStats(progress, number).seen.filter(id => lessons.get(number)[id])).size;
}

function renderLessons() {
  const words = lessons.get(lesson);
  const count = seenCount(lesson);
  const round = savedRound(lesson);
  const canResume = round && round.matched.length < round.left.length;
  const writing = savedRound(lesson, "writing");
  const resumeWriting = writing && (writing.feedback === true || !isRoundComplete(writing));
  const lessonButtons = [...lessons].map(([number, entries]) => {
    const done = seenCount(number);
    const current = number === lesson;
    return `<button class="lesson-link" type="button" data-lesson="${number}" aria-pressed="${current}">
      <span class="lesson-tile" aria-hidden="true">${done === entries.length ? "✓" : '<span class="mini-book"></span>'}</span>
      <span class="lesson-name">${lessonTabTitle(number)}</span>
      <span class="lesson-count">${done}/${entries.length}</span>
    </button>`;
  }).join("");

  main.innerHTML = `
    <section class="intro" aria-labelledby="page-title">
      <h1 id="page-title">Слова уроков</h1>
      <p>Нажми на слово, чтобы услышать произношение.</p>
      <p>Очки считаются до закрытия или обновления страницы. Новое занятие начинается с нуля.</p>
    </section>
    <div class="workspace">
      <nav class="lesson-picker" aria-label="Выбор урока">
        <h2>Уроки</h2><div class="lesson-links">${lessonButtons}</div>
      </nav>
      <div class="lesson-content">
        <section class="hero" aria-labelledby="lesson-title">
          <div class="hero-content">
            <h2 id="lesson-title">${lessonTitle(lesson)}</h2>
            <p>Сопоставлено <strong>${count} из ${words.length}</strong></p>
            <progress class="lesson-meter" aria-label="Сопоставлено слов" value="${count}" max="${words.length}"></progress>
            <button class="primary-button" type="button" data-action="play">${canResume ? "Продолжить игру" : "Соедини слова"} <span aria-hidden="true">→</span></button>
            <button class="primary-button writing-start" type="button" data-action="write">${resumeWriting ? "Продолжить перевод" : "Напиши перевод"}</button>
          </div>
          <div class="hero-art" aria-hidden="true">
            <span class="lace"></span><span class="art-card back-card"></span>
            <span class="art-card front-card"><span class="art-line"></span><span class="art-line short"></span></span>
            <span class="art-sparkle">✦</span><span class="art-dot"></span>
          </div>
        </section>
        <div class="section-title"><h2>Словарь</h2><span>${words.length} карточек</span></div>
        <p class="notice" id="voice-error" hidden></p>
        <ul class="dictionary">${words.map(word => `<li>
          <button class="word-card" type="button" data-speak="${word.id}" aria-label="Произнести ${escapeHtml(word.en)}" aria-describedby="translation-${word.id}">
            <span class="word-text"><strong lang="en">${escapeHtml(word.en)}</strong><span id="translation-${word.id}">${escapeHtml(word.ru)}</span></span>
            <span class="sound-icon">${speaker}</span>
          </button>
        </li>`).join("")}</ul>
      </div>
    </div>`;
}

function renderGame() {
  if (gameMode === "writing") { renderWriting(); return; }
  const words = lessons.get(lesson);
  const round = savedRound(lesson);
  const finished = isRoundComplete(round);
  const wordButtons = (side, field, lang) => round[side].map(id => {
    const isMatched = round.matched.includes(id);
    const isSelected = selected[side] === id;
    const className = isMatched ? "is-matched" : isSelected ? (wrong ? "is-wrong" : "is-selected") : "";
    return `<button class="game-card ${className}" type="button" lang="${lang}" data-side="${side}" data-id="${id}"
      aria-pressed="${isSelected}" ${isMatched ? "disabled" : ""}>
      ${escapeHtml(words[id][field])}
      ${isMatched ? '<span class="pair-check" aria-hidden="true">✓</span>' : ""}
    </button>`;
  }).join("");

  main.innerHTML = `
    <div class="game">
      <button class="back-button" type="button" data-action="back"><span aria-hidden="true">←</span> ${lessonTitle(lesson).replace("Урок", "К уроку")}</button>
      <section class="game-heading">
        <h1 id="game-title" tabindex="-1">Соедини слова</h1>
        <p>Нажми на слово и его перевод.</p>
        <div class="game-count"><span>Пары</span><strong>${round.matched.length} из ${round.left.length}</strong></div>
        <progress class="game-meter" aria-label="Пары в раунде" value="${round.matched.length}" max="${round.left.length}"></progress>
      </section>
      <p class="notice" id="voice-error" hidden></p>
      <div class="game-feedback ${wrong ? "negative" : ""}" aria-hidden="true">${feedback || "&nbsp;"}</div>
      ${finished ? `<section class="result">
        <span class="result-star" aria-hidden="true">★</span>
        <h2>Раунд пройден!</h2>
        <p>${round.bonus ? "Без ошибок · +20 звёзд" : `Ошибок: ${round.mistakes}`}</p>
        <button class="primary-button" type="button" data-action="next">Следующий раунд <span aria-hidden="true">→</span></button>
      </section>` : `<div class="game-board">
        <section aria-labelledby="russian-title"><h2 id="russian-title">По-русски</h2>${wordButtons("left", "ru", "ru")}</section>
        <section aria-labelledby="english-title"><h2 id="english-title">По-английски</h2>${wordButtons("right", "en", "en")}</section>
      </div>`}
    </div>`;
}

function renderWriting() {
  const round = savedRound(lesson, "writing");
  const complete = isRoundComplete(round);
  const id = round.feedback === true ? round.promptId
    : round.left.find(candidate => !round.matched.includes(candidate) && !(round.skipped ?? []).includes(candidate));
  const word = lessons.get(lesson)[id];
  main.innerHTML = `
    <div class="game">
      <button class="back-button" type="button" data-action="back">${lessonTitle(lesson).replace("Урок", "К уроку")}</button>
      <section class="game-heading">
        <h1 id="game-title" tabindex="-1">Напиши перевод</h1>
        <p>Введи английский перевод русского термина.</p>
        <div class="game-count"><span>Слова</span><strong>${round.matched.length + (round.skipped ?? []).length} из ${round.left.length}</strong></div>
        <progress class="game-meter" aria-label="Слова в раунде" value="${round.matched.length + (round.skipped ?? []).length}" max="${round.left.length}"></progress>
      </section>
      <p class="notice" id="voice-error" hidden></p>
      ${word ? `<form id="writing-form" class="writing-form">
        <h2 class="writing-prompt">${escapeHtml(word.ru)}</h2>
        <label for="written-answer">Перевод на английский</label>
        <input id="written-answer" name="answer" type="text" lang="en" autocomplete="off" autocorrect="off"
          autocapitalize="none" spellcheck="false" enterkeyhint="done" required
          value="${escapeHtml(round.answer ?? "")}" ${round.feedback === true ? "readonly" : ""}
          aria-describedby="writing-feedback">
        <p id="writing-feedback" role="status">${round.feedback === true ? "Верно!" : round.feedback === false ? "Попробуй ещё раз." : ""}</p>
        ${round.feedback === true ? "" : '<button class="primary-button" type="submit">Проверить</button><button class="back-button" type="button" data-action="writing-skip">Пропустить слово</button>'}
      </form>` : ""}
      ${complete ? `<section class="result">
        <h2>Раунд пройден!</h2><p>Верно: ${round.matched.length} · пропущено: ${(round.skipped ?? []).length}</p><p>Ошибок: ${round.mistakes}${round.bonus ? " · +20 звёзд" : ""}</p>
        <button class="primary-button" type="button" data-action="next">Следующий раунд</button>
      </section>` : round.feedback === true
        ? '<button class="primary-button" type="button" data-action="writing-next">Следующее слово</button>' : ""}
    </div>`;
}

main.addEventListener("input", event => {
  if (event.target.id !== "written-answer") return;
  const round = savedRound(lesson, "writing");
  if (!round || round.feedback === true) return;
  round.answer = event.target.value;
  round.feedback = null;
  const output = document.querySelector("#writing-feedback");
  if (output) output.textContent = "";
});

main.addEventListener("submit", event => {
  if (event.target.id !== "writing-form") return;
  event.preventDefault();
  const input = document.querySelector("#written-answer");
  const result = answerWritten(progress, lesson, input.value, lessons.get(lesson));
  if (!result) return;
  render();
  if (result.correct) {
    const round = savedRound(lesson, "writing");
    speak(lessons.get(lesson)[round.promptId].en);
    main.querySelector(result.complete ? '[data-action="next"]' : '[data-action="writing-next"]').focus({ preventScroll: true });
  } else {
    const retry = document.querySelector("#written-answer");
    retry.focus({ preventScroll: true });
    retry.select();
  }
});

function render() {
  renderScore();
  if (playing) renderGame();
  else renderLessons();
}

function openGame(next) {
  clearTimeout(resetFeedback);
  selected = { left: null, right: null };
  wrong = false;
  feedback = "";
  const round = savedRound(lesson, gameMode);
  if (next || !round || isRoundComplete(round)) {
    startRound(progress, lesson, lessons.get(lesson), Math.random, gameMode);
  }
  playing = true;
  render();
  document.querySelector("#game-title").focus({ preventScroll: true });
  window.scrollTo(0, 0);
}

function choose(side, id) {
  if (wrong) return;
  selected[side] = selected[side] === id ? null : id;
  if (selected.left === null || selected.right === null) {
    render();
    main.querySelector(`[data-side="${side}"][data-id="${id}"]`)?.focus({ preventScroll: true });
    return;
  }
  const result = answerPair(progress, lesson, selected.left, selected.right);
  if (!result) return;
  if (result.correct) {
    feedback = result.complete ? "" : `Верно! +${result.earned} ★`;
    announce(result.complete ? "Раунд пройден!" : feedback);
    selected = { left: null, right: null };
    render();
    speak(lessons.get(lesson)[id].en);
    main.querySelector(result.complete ? '[data-action="next"]' : `[data-side="${side}"]:not(:disabled)`)?.focus({ preventScroll: true });
    return;
  }
  wrong = true;
  feedback = "Попробуй другую пару";
  announce(feedback);
  render();
  resetFeedback = setTimeout(() => {
    wrong = false;
    selected = { left: null, right: null };
    feedback = "";
    announce("");
    render();
    main.querySelector(`[data-side="${side}"][data-id="${id}"]`)?.focus({ preventScroll: true });
  }, 650);
}

main.addEventListener("click", event => {
  const button = event.target.closest("button");
  if (!button) return;
  if (button.dataset.lesson) {
    const picker = main.querySelector(".lesson-links");
    const previousScroll = picker.scrollLeft;
    lesson = progress.lesson = button.dataset.lesson;
    render();
    main.querySelector(".lesson-links").scrollLeft = previousScroll;
    main.querySelector(`[data-lesson="${lesson}"]`).focus({ preventScroll: true });
  } else if (button.dataset.speak !== undefined) {
    speak(lessons.get(lesson)[Number(button.dataset.speak)].en);
  } else if (button.dataset.side) {
    choose(button.dataset.side, Number(button.dataset.id));
  } else if (button.dataset.action === "writing-skip") {
    if (!skipWritten(progress, lesson)) return;
    render();
    announce("Слово пропущено.");
    main.querySelector("#written-answer, [data-action='next']")?.focus({ preventScroll: true });
  } else if (button.dataset.action === "writing-next") {
    const round = savedRound(lesson, "writing");
    round.feedback = null;
    round.answer = "";
    render();
    document.querySelector("#written-answer").focus({ preventScroll: true });
  } else if (["play", "write", "next"].includes(button.dataset.action)) {
    if (button.dataset.action !== "next") gameMode = button.dataset.action === "write" ? "writing" : "matching";
    openGame(button.dataset.action === "next");
  } else if (button.dataset.action === "back") {
    clearTimeout(resetFeedback);
    playing = false;
    render();
    main.querySelector('[data-action="play"]').focus({ preventScroll: true });
    window.scrollTo(0, 0);
  } else if (button.dataset.action === "reload") {
    location.reload();
  }
});

async function initialize() {
  try {
    const response = await fetch("./vocabulary.tsv");
    if (!response.ok) throw new Error("Ошибка загрузки");
    lessons = parseVocabulary(await response.text());
    lesson = lessons.has(progress.lesson) ? progress.lesson : lessons.keys().next().value;
    progress.lesson = lesson;
    render();
    const current = main.querySelector(`[data-lesson="${lesson}"]`);
    if (current && lesson !== lessons.keys().next().value) {
      current.scrollIntoView({ block: "nearest", inline: "center" });
    }
  } catch {
    main.innerHTML = '<p class="load-message">Не удалось открыть словарь.</p><button class="primary-button" type="button" data-action="reload">Повторить</button>';
  }
}

initialize();
if ("serviceWorker" in navigator) {
  const hadController = Boolean(navigator.serviceWorker.controller);
  navigator.serviceWorker.addEventListener("controllerchange", () => {
    if (hadController && !playing) location.reload();
  });
  navigator.serviceWorker.register("./sw.js", { updateViaCache: "none" })
    .then(registration => registration.update()).catch(() => {});
}
