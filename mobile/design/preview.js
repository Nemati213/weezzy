'use strict';

const people = [
  ['Саша', 'ИВТ', 3, 'Снимаю на мыльницу. Ищу ребят на хакатон', 'Kotlin, Фотография, Хакатоны'],
  ['Лёша', 'КТ', 2, 'Делаю синтезатор из старой клавиатуры. Кто хочет поиграть вместе?', 'Электроника, Музыка'],
  ['Азиз', 'ИС', 4, 'Хочу собрать карту мест, где можно спокойно поработать между парами.', 'Java, Городские проекты'],
  ['Александра', 'Мультимедиа', 2, 'Вечерами монтирую короткий метр про общагу. Нужна помощь со звуком.', 'Кино, Музыка'],
];
const roles = [
  ['Android-разработчик', 'Kotlin, Compose', 'Нужен экран карты с фильтрами по корпусам и датам.'],
  ['Дизайнер', 'Figma', 'Придумать, как собрать лекции, выставки и квартирники на одной карте.'],
];
const tabs = ['Люди', 'Команды', 'Обеды', 'Профиль'];
const icons = ['discover', 'group', 'bowl', 'me'];
const times = ['Сейчас', 'Через 30 мин', 'Через час'];
const places = ['Кронверкский, 49', 'Ломоносова, 9', 'Биржевая линия, 14'];
const topics = ['Просто поболтать', 'Учёба', 'Стартапы', 'Карьера в ИТ', 'Новые знакомства'];
const frame = document.querySelector('article');
const modal = document.querySelector('dialog');
let tab, current, votes, applied, lunch;

function reset() {
  tab = 0;
  current = 0;
  votes = {};
  applied = new Set();
  lunch = { place: 0, topic: 0, time: 1, active: false };
  render();
}

const icon = name => '<img alt="" src="icons/' + name + '.svg">';
const photo = i => 'style="--x:' + (i % 2 * 100) + '%;--y:' + (i < 2 ? 0 : 100) + '%"';
const command = (action, label, cls = '', text = label, extra = '') =>
  `<button data-action="${action}" class="${cls}" aria-label="${label}" ${extra}>${text}</button>`;
const primary = (action, label) => command(action, label, 'primary');
const row = (action, title, sub, start = '', symbol = 'arrow') =>
  command(action, title, 'row', start + '<span>' + title + '<small>' + sub + '</small></span>' + icon(symbol));
const personRow = i => row('person:' + i, people[i][0], study(i), `<span class="photo thumb" ${photo(i)}></span>`);
const study = i => people[i][1] + ', ' + people[i][2] + ' курс';

function card(i) {
  if (i === people.length) {
    return `<section class="end"><h2>Пока это все</h2>
      ${command('prev', 'Вернуться назад')}</section>`;
  }
  const [name, , , bio] = people[i];
  const buttons = votes[i]
    ? command('undo', votes[i] === 'like' ? 'Отменить лайк' : 'Отменить отказ', 'undo', icon('reset'))
    : command('like', 'Нравится', 'like', icon('like')) + command('pass', 'Не интересно', 'pass', icon('close'));
  return `<section class="portrait photo" ${photo(i)}>
    <div class="summary">
      ${command('person:' + i, 'Открыть профиль ' + name, 'name', name + icon('arrow'))}
      <div class="study">${study(i)}</div>
      <p>${bio}</p>
    </div>
    <div class="votes">${buttons}</div>
  </section>`;
}

function feed() {
  const pages = Array.from({length: people.length + 1}, (_, i) =>
    `<div class="page" ${i === current ? '' : 'inert'}>${card(i)}</div>`).join('');
  return `<div class="feed">
    <div class="track" style="transform:translateY(-${current * 100}%)">${pages}</div>
    <div class="bar"><img class="brand" alt="weezzy" src="art/weezzy.svg">
      ${command('matches', 'Матчи', 'inbox', icon('chats'))}</div>
    ${command('prev', 'Предыдущая анкета', 'assist')}
    ${command('next', 'Следующая анкета', 'assist')}
  </div>`;
}

function team() {
  const members = [1, 3, 2].map(i => command('person:' + i, people[i][0], 'photo member', '', photo(i)));
  const list = roles.map(([name, skills], i) => row('role:' + i, name,
    applied.has(i) ? 'Отклик отправлен' : skills, '', applied.has(i) ? 'check' : 'arrow'));
  return `<div class="content">
    <div class="toolbar">${command('mine', 'Мои команды')}</div>
    <div class="members">${members.join('')}</div>
    <h1>Орбита</h1>
    <p>Делаем карту событий ИТМО. Хотим, чтобы на ней были и лекции, и квартирники.</p>
    <h3>Кого ищем</h3>${list.join('')}</div>`;
}

function field(key, label, options) {
  return `<label class="field"><span class="caption">${label}</span>
    <select data-field="${key}">${options.map((name, i) =>
      `<option value="${i}" ${lunch[key] === i ? 'selected' : ''}>${name}</option>`).join('')}</select></label>`;
}


function meal() {
  if (lunch.active) {
    return `<div class="content wait"><h2>Ищем компанию</h2>
      <p>${places[lunch.place]}, ${times[lunch.time].toLowerCase()}</p>
      <p>${topics[lunch.topic]}</p></div>${primary('cancel', 'Отменить поиск')}`;
  }
  const options = times.map((label, i) =>
    command('time:' + i, label, '', label, 'aria-pressed="' + (i === lunch.time) + '"'));
  return `<div class="content">
    <div class="toolbar">${command('info', 'Как это работает?')}</div>
    <h1>Где пообедаем?</h1>
    ${field('place', 'Корпус', places)}
    <div class="field">Когда<div class="times">${options.join('')}</div></div>
    ${field('topic', 'О чём поговорим', topics)}
    </div>${primary('find', 'Найти компанию')}`;
}

function profile() {
  return `<div class="content"><h1>Мой профиль</h1>
    ${row('matches', 'Матчи', 'Взаимные знакомства')}
    ${row('mine', 'Мои команды', 'Отклики на позиции')}
    ${row('votes', 'Мои решения', 'Посмотреть и отменить')}
    ${command('reset', 'Сбросить демо', 'reset')}</div>`;
}

function show(title, content, action = '') {
  modal.innerHTML = command('dismiss', 'Закрыть', 'dismiss', icon('close')) +
    `<h2 id="modal-heading">${title}</h2>${content}${action}`;
  if (!modal.open) modal.showModal();
  modal.scrollTop = 0;
}

function render() {
  frame.innerHTML = [feed, team, meal, profile][tab]() +
    `<nav aria-label="Разделы">${tabs.map((name, i) => command('tab:' + i, name, '',
      icon(icons[i]) + name, tab === i ? 'aria-current="page"' : '')).join('')}</nav>`;
}

function act(action) {
  if (moving || drag) return;
  const [key, arg] = action.split(':');
  const i = Number(arg);
  switch (key) {
    case 'reset': reset(); break;
    case 'tab': tab = i; break;
    case 'prev': return move(-1);
    case 'next': return move(1);
    case 'like':
    case 'pass':
      votes[current] = key;
      return move(1, key);
    case 'undo': delete votes[current]; break;
    case 'person':
      return show(people[i][0], `<div class="photo large" ${photo(i)}></div>
        <p class="byline">${study(i)}</p><p>${people[i][3]}</p><h3>Общее</h3><p>${people[i][4]}</p>`);
    case 'matches':
      return show('Матчи', votes[2] === 'like' ? personRow(2) : '<p>Здесь появятся взаимные лайки.</p>');
    case 'votes': {
      const decisions = Object.keys(votes).map(k => row('review:' + k, people[k][0],
        votes[k] === 'like' ? 'Лайк' : 'Отказ'));
      return show('Мои решения', decisions.join('') || '<p>Вы ещё не голосовали.</p>');
    }
    case 'review': current = i; tab = 0; break;
    case 'mine':
      return show('Мои команды', '<p>Вы пока не состоите в командах.</p>' +
        [...applied].map(k => row('role:' + k, roles[k][0], 'Орбита, на рассмотрении')).join(''));
    case 'role':
      return show(roles[i][0], '<div class="caption">Орбита / ' + roles[i][1] + '</div><p>' +
        roles[i][2] + '</p>', applied.has(i) ? primary('withdraw:' + i, 'Отозвать отклик')
          : primary('apply:' + i, 'Откликнуться'));
    case 'apply': applied.add(i); break;
    case 'withdraw': applied.delete(i); break;
    case 'time': lunch.time = i; break;
    case 'find': lunch.active = true; break;
    case 'cancel': lunch.active = false; break;
    case 'info': return show('Обед в компании', '<p>Выбери корпус, время и тему. Обычно собирается группа из 3–4 человек. Ближе к началу можно встретиться вдвоём.</p><p>В этом макете заявки на сервер не отправляются.</p>');
  }
  modal.close();
  render();
}

document.addEventListener('click', event => {
  const button = event.target.closest('button');
  if (!button) return;
  act(button.dataset.action);
});
document.addEventListener('change', event => {
  const select = event.target;
  if (!select.dataset.field) return;
  lunch[select.dataset.field] = Number(select.value);
  render();
});

let moving = false;
let drag = null;

async function move(step, vote) {
  const track = frame.querySelector('.track');
  if (moving || !track) return;
  const target = Math.max(0, Math.min(people.length, current + step));
  const transform = 'translateY(-' + target * 100 + '%)';
  const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
  moving = true;
  if (!reduced) {
    if (vote) {
      const button = track.children[current].querySelector('.' + vote);
      await button.animate([{transform:'scale(1)'}, {transform:'scale(1.24)'}, {transform:'scale(1)'}],
        {duration: 160}).finished;
    }
    await track.animate([{transform: track.style.transform}, {transform}], {
      duration: target === current ? 200 : 290, easing: 'cubic-bezier(.2,.72,.24,1)'
    }).finished;
  }
  track.style.transform = transform;
  const match = vote === 'like' && current === 2;
  if (vote) track.children[current].innerHTML = card(current);
  track.children[current].inert = true;
  current = target;
  track.children[current].inert = false;
  moving = false;
  if (match) show('Это взаимно!', personRow(2), primary('dismiss', 'Продолжить'));
}

frame.addEventListener('pointerdown', event => {
  const feed = event.target.closest('.feed');
  if (!feed || moving || event.button !== 0 || !event.isPrimary) return;
  drag = {feed, id: event.pointerId, y: event.clientY, start: event.timeStamp, dy: 0};
});
frame.addEventListener('pointermove', event => {
  if (event.pointerId !== drag?.id) return;
  const dy = event.clientY - drag.y;
  if (!drag.dy && Math.abs(dy) < 6) return;
  drag.feed.setPointerCapture(event.pointerId);
  const height = drag.feed.clientHeight;
  const edge = (current === 0 && dy > 0) || (current === people.length && dy < 0);
  drag.dy = Math.max(-height, Math.min(height, edge ? dy / 6 : dy));
  drag.feed.querySelector('.track').style.transform =
    'translateY(' + (drag.dy - current * height) + 'px)';
});

function release(event) {
  if (event.pointerId !== drag?.id) return;
  const {feed, dy, start} = drag;
  drag = null;
  if (!dy) return;
  const flick = Math.abs(dy) > 25 && Math.abs(dy) / (event.timeStamp - start) > .42;
  const turn = event.type === 'pointerup' && (flick || Math.abs(dy) > feed.clientHeight * .17);
  move(turn ? -Math.sign(dy) : 0);
}
frame.addEventListener('pointerup', release);
frame.addEventListener('pointercancel', release);
frame.addEventListener('lostpointercapture', release);

let wheelTime = -Infinity;
frame.addEventListener('wheel', event => {
  if (tab !== 0 || modal.open || event.ctrlKey) return;
  event.preventDefault();
  const elapsed = event.timeStamp - wheelTime;
  wheelTime = event.timeStamp;
  if (elapsed > 120 && !drag && event.deltaY) move(Math.sign(event.deltaY));
}, {passive: false});
document.addEventListener('keydown', event => {
  if (tab || modal.open || drag || event.repeat) return;
  if (event.key === 'ArrowDown') move(1);
  if (event.key === 'ArrowUp') move(-1);
});
reset();
