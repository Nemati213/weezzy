'use strict';

const people = [
  ['Саша', 'ИВТ', 3, 'Снимаю на мыльницу. Ищу ребят на хакатон', 'Kotlin, Фотография, Хакатоны'],
  ['Лёша', 'КТ', 2, 'Делаю синтезатор из старой клавиатуры. Кто хочет поиграть вместе?', 'Электроника, Музыка'],
  ['Азиз', 'ИС', 4, 'Хочу собрать карту мест, где можно спокойно поработать между парами.', 'Java, Городские проекты'],
  ['Александра', 'Мультимедиа', 2, 'Вечерами монтирую короткий метр про общагу. Нужна помощь со звуком.', 'Кино, Музыка'],
];
const teams = [
  {
    name: 'Орбита',
    purpose: 'Делаем карту событий ИТМО. Хотим, чтобы на ней были и лекции, и квартирники.',
    about: 'Собираемся по средам на Кронверкском. Первую версию хотим показать к весне.',
    owner: 2,
    members: [['Лёша', 'Бэкенд', 1], ['Александра', 'Контент', 3], ['Азиз', 'Карты и данные', 2]],
    positions: [
      {name: 'Android-разработчик', text: 'Нужен экран карты с фильтрами по корпусам и датам.',
        common: ['Kotlin', 'Compose'], other: ['Google Maps SDK'], seats: 1, days: 6,
        ad: ['Собираем мобильную часть', 'Бэкенд уже отдаёт события, не хватает приложения.']},
      {name: 'Дизайнер', text: 'Придумать, как собрать лекции, выставки и квартирники на одной карте.',
        common: [], other: ['Figma'], seats: 2, days: 12, ad: ['Ищем дизайнера']},
    ],
  },
  {
    name: 'Общага, дубль два',
    purpose: 'Снять короткий метр про общагу и успеть подать его на студенческий фестиваль.',
    owner: 0,
    members: [['Александра', 'Режиссёр', 3]],
    positions: [
      {name: 'Звукорежиссёр', text: 'Записать звук на площадке и свести три сцены.',
        common: [], other: ['Запись звука', 'Ableton Live', 'Сведение'], seats: 1, days: 1,
        ad: ['Нужен звук']},
    ],
  },
  {
    name: 'Третий не лишний',
    purpose: 'Едем на хакатон в эти выходные, задачу выбираем на месте.',
    owner: 0,
    members: [['Дима', 'Бэкенд'], ['Катя', 'Аналитик']],
    positions: [
      {name: 'Третий участник', text: 'Нужен человек, который соберёт презентацию и выступит с ней на защите.',
        common: [], other: [], seats: 1, days: 0, ad: ['Ищем третьего']},
    ],
  },
  {
    name: 'Межфакультетская лаборатория киберфизических систем: сборная на всероссийскую олимпиаду по робототехнике',
    purpose: 'Готовим сборную к финалу олимпиады: проектируем манипулятор, который сортирует детали на конвейере, ' +
      'пишем для него систему управления и компьютерное зрение, собираем стенд и защищаем проект перед жюри.\n' +
      'После финала хотим оставить стенд в университете, чтобы на нём учились следующие команды.',
    about: 'Встречаемся два раза в неделю в лаборатории на Биржевой. Детали, датчики и доступ к станкам есть.\n' +
      'Опыт в робототехнике не обязателен, первые две недели разбираемся вместе.',
    owner: 1,
    members: [['Саша', 'Инженер-конструктор', 0], ['Константин-Александр', 'Руководитель направления компьютерного зрения'],
      ['Азиз', 'Программист контроллеров', 2], ['Лёша', 'Электронщик', 1], ['Вика', 'Аналитик'],
      ['Тимур', 'Инженер-конструктор'], ['Соня', 'Менеджер проекта']],
    positions: [
      {name: 'Разработчик системы управления манипулятором и интеграции с конвейером',
        text: 'Связать контроллер манипулятора с камерой и конвейером, настроить обмен сообщениями и аварийную остановку.',
        common: ['Kotlin', 'Java', 'Электроника'],
        other: ['ROS 2', 'C++', 'Программирование микроконтроллеров STM32', 'Docker', 'Linux', 'Git', 'CAN'],
        seats: 3, days: 40,
        ad: ['Расширяем сборную перед финалом', 'Нужны люди, готовые заниматься проектом до конца февраля.']},
      {name: 'Инженер по компьютерному зрению', common: ['Java'], other: ['Python', 'OpenCV', 'PyTorch'],
        text: 'Распознавать тип и положение детали.', seats: 2, days: 40, ad: ['Расширяем сборную перед финалом']},
      {name: 'Технический писатель', common: [], other: ['LaTeX'], seats: 1, days: 14, ad: ['Готовим документацию']},
      {name: 'Дизайнер презентации', common: [], other: ['Figma'], seats: 1, days: 21, ad: ['Готовим защиту']},
      {name: 'Помощник на стенде', common: [], other: [], seats: 5, days: 3, ad: ['Собираем стенд']},
    ],
  },
  {
    name: 'Го',
    purpose: 'Турнир по го.',
    owner: 0,
    members: [['Ян', 'Капитан']],
    positions: [{name: 'Игрок', common: [], other: [], seats: 2, days: 9, ad: ['Набор']}],
  },
];
const decks = [people, teams];
const tabs = ['Люди', 'Команды', 'Обеды', 'Профиль'];
const icons = ['discover', 'group', 'bowl', 'me'];
const times = ['Сейчас', 'Через 30 мин', 'Через час'];
const places = ['Кронверкский, 49', 'Ломоносова, 9', 'Биржевая линия, 14'];
const topics = ['Просто поболтать', 'Учёба', 'Стартапы', 'Карьера в ИТ', 'Новые знакомства'];
const sp = [8, 10, 12, 14, 18, 20, 24, 30, 100];
const fonts = {
  100: sp,
  130: [10.4, 13, 15.6, 18.8, 21.6, 23.6, 26.4, 30, 100],
  150: [12, 15, 18, 22, 24, 26, 28, 30, 100],
  200: [16, 20, 24, 26, 30, 34, 36, 38, 100],
};
const frame = document.querySelector('article');
const modal = document.querySelector('dialog');
let tab, at, votes, applied, font, lunch;

function reset() {
  tab = 0;
  at = [0, 0];
  votes = {};
  applied = new Set();
  font = 100;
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
const plural = new Intl.PluralRules('ru');
const count = (n, one, few, many) => n + ' ' + ({one, few}[plural.select(n)] || many);
const seats = position => count(position.seats, 'место', 'места', 'мест');
const tag = (name, cls = '') => `<span class="tag ${cls}">${name}</span>`;
const study = i => people[i][1] + ', ' + people[i][2] + ' курс';

function scaled(size) {
  const i = Math.max(1, sp.findIndex(value => value >= size));
  const part = (size - sp[i - 1]) / (sp[i] - sp[i - 1]);
  return fonts[font][i - 1] + part * (fonts[font][i] - fonts[font][i - 1]);
}

function scaleText(root) {
  if (font === 100) return;
  const sizes = [...root.querySelectorAll('*')].map(node => [node, parseFloat(getComputedStyle(node).fontSize)]);
  sizes.forEach(([node, size]) => { node.style.fontSize = scaled(size) + 'px'; });
}

const cuts = ['tight', 'title', 'goal', 'skills', 'others', 'nogoal', 'nonote', 'oneline'];

function fit() {
  frame.querySelectorAll('.page .team').forEach(team => {
    team.classList.remove(...cuts);
    for (const [i, cut] of cuts.entries()) {
      const fits = team.scrollHeight <= team.clientHeight;
      if (fits && (i > 2 || team.firstElementChild.clientHeight >= 150)) break;
      team.classList.add(cut);
    }
  });
}

function until({days}) {
  if (days === 0) return 'набор сегодня до 23:59';
  if (days === 1) return 'набор до завтра, 23:59';
  const date = new Date();
  date.setDate(date.getDate() + days);
  return 'набор до ' + date.toLocaleDateString('ru', {day: 'numeric', month: 'long'});
}

function page(i) {
  if (i === decks[tab].length) {
    return `<section class="end"><h2>Пока это все</h2>
      ${command('prev', 'Вернуться назад')}</section>`;
  }
  return tab ? teamCard(i) : card(i);
}

function card(i) {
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
  const pages = Array.from({length: decks[tab].length + 1}, (_, i) =>
    `<div class="page" ${i === at[tab] ? '' : 'inert'}>${page(i)}</div>`).join('');
  const link = tab ? command('mine', 'Мои команды') : command('matches', 'Матчи', 'inbox', icon('chats'));
  return `<div class="feed">
    <div class="track" style="transform:translateY(-${at[tab] * 100}%)">${pages}</div>
    <div class="bar"><img class="brand" alt="weezzy" src="art/weezzy.svg">${link}</div>
    ${command('prev', tab ? 'Предыдущая команда' : 'Предыдущая анкета', 'assist')}
    ${command('next', tab ? 'Следующая команда' : 'Следующая анкета', 'assist')}
  </div>`;
}

const face = ([, , i], cls) => i === undefined
  ? `<span class="${cls} faceless">${icon('me')}</span>`
  : `<span class="photo ${cls}" ${photo(i)}></span>`;

function tiles(t) {
  const {members} = teams[t];
  const shown = members.length > 3 ? 2 : members.length;
  const rest = members.slice(shown);
  return members.slice(0, shown).map((member, m) =>
    command('member:' + t + '.' + m, member[0] + ', ' + member[1], 'member',
      face(member, 'shot') + `<span class="label"><b>${member[0]}</b><small>${member[1]}</small></span>`)).join('') +
    (rest.length ? command('team:' + t, 'Ещё ' + count(rest.length, 'участник', 'участника', 'участников'), 'member more',
      `<span class="stack">${rest.slice(0, 3).map(member => face(member, 'thumb')).join('')}</span>
       <span class="label"><b>Ещё ${rest.length}</b></span>`) : '');
}

function positionPanel(t) {
  const position = teams[t].positions[0];
  const {name, text, common, other} = position;
  const sent = applied.has(t + '.0');
  const skills = [...common, ...other];
  const shown = skills.length > 5 ? 4 : skills.length;
  const brief = Math.min(2, skills.length);
  const tags = skills.slice(0, shown).map((skill, i) =>
    tag(skill, (i < common.length ? 'common ' : '') + (i < brief ? '' : 'late')));
  const detail = skills.length
    ? `<span class="tags">${tags.join('')}${shown < skills.length ? tag('+' + (skills.length - shown), 'late') : ''}
       ${brief < skills.length ? tag('+' + (skills.length - brief), 'brief') : ''}</span>`
    : `<span class="hint">${text || 'Навыки не указаны'}</span>`;
  const note = sent ? 'Отклик отправлен' : common.length ? 'Подходит по навыкам' : 'Ищут в команду';
  const spoken = [note + ': ' + name, seats(position) + ', ' + until(position),
    common.length && 'Общие навыки: ' + common.join(', '),
    other.length && 'Другие навыки: ' + other.join(', ')].filter(Boolean).join('. ');
  return command('role:' + t + '.0', spoken, 'position', `<span class="caption note">${note}</span>
    <span class="role"><span>${name}</span>${icon(sent ? 'check' : 'arrow')}</span>
    <span class="caption">${seats(position)}, ${until(position)}</span>${detail}`);
}

function teamCard(t) {
  const {name, purpose, members, positions} = teams[t];
  const others = positions.slice(1);
  const bare = members.every(member => member[2] === undefined);
  return `<section class="team">
    <div class="members ${bare ? 'bare' : ''}">${tiles(t)}</div>
    <div class="about">
      ${command('team:' + t, 'О команде ' + name, 'name', `<span>${name}</span>${icon('arrow')}`)}
      <p>${purpose}</p>
      ${positionPanel(t)}
      ${others.length ? row('team:' + t, 'Ещё ' + count(others.length, 'позиция', 'позиции', 'позиций'),
        others.map(position => position.name).join(', ')) : ''}
      ${command('role:' + t + '.0', applied.has(t + '.0') ? 'Мой отклик' : 'Откликнуться',
        applied.has(t + '.0') ? 'primary quiet' : 'primary')}
    </div>
  </section>`;
}

function teamSheet(t) {
  const {name, purpose, about, owner, members, positions} = teams[t];
  const people = members.map((member, m) => row('member:' + t + '.' + m, member[0],
    member[1] + (m === owner ? ', владелец' : ''), face(member, 'thumb')));
  const list = positions.map((position, p) => {
    const sent = applied.has(t + '.' + p);
    const common = position.common.length ? '<br>Общие навыки: ' + position.common.join(', ') : '';
    return row('role:' + t + '.' + p, position.name,
      sent ? 'Отклик отправлен' : seats(position) + ', ' + until(position) + common, '', sent ? 'check' : 'arrow');
  });
  return show(name, `<p>${purpose}</p>${about ? `<h3>О команде</h3><p>${about}</p>` : ''}
    <h3>Кого ищем</h3>${list.join('')}<h3>Участники</h3>${people.join('')}`);
}

function positionSheet(key) {
  const [t, p] = key.split('.');
  const position = teams[t].positions[p];
  const {name, text, common, other, ad} = position;
  const sent = applied.has(key);
  const groups = [
    common.length && `<h3>Общие навыки</h3><div class="tags">${common.map(skill => tag(skill, 'common')).join('')}</div>`,
    other.length && `<h3>${common.length ? 'Другие навыки' : 'Навыки'}</h3>
      <div class="tags">${other.map(skill => tag(skill)).join('')}</div>`,
    !sent && !common.length && other.length && '<p class="caption">Общих навыков нет, но откликнуться можно.</p>',
    ad[1] && `<h3>${ad[0]}</h3><p>${ad[1]}</p>`,
  ].filter(Boolean).join('');
  return show(name, `<div class="caption">${teams[t].name}</div>
    <div class="caption">${seats(position)}, ${until(position)}</div>${text ? `<p>${text}</p>` : ''}${groups}
    ${sent ? '<h3>Отклик отправлен</h3><p>Ответ владельца придёт в уведомления.</p>'
      : `<label class="field">Сообщение команде (необязательно)
        <textarea rows="3" maxlength="2000"></textarea></label>`}`,
    sent ? command('withdraw:' + key, 'Отозвать отклик', 'primary quiet') : primary('apply:' + key, 'Откликнуться'));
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
    <div class="field">Размер шрифта<div class="times">${Object.keys(fonts).map(size =>
      command('font:' + size, size + '%', '', size + '%', `aria-pressed="${font === Number(size)}"`)).join('')}</div></div>
    ${command('reset', 'Сбросить демо', 'reset')}</div>`;
}

function show(title, content, action = '') {
  modal.innerHTML = command('dismiss', 'Закрыть', 'dismiss', icon('close')) +
    `<h2 id="modal-heading">${title}</h2>${content}${action}`;
  scaleText(modal);
  if (!modal.open) modal.showModal();
  modal.scrollTop = 0;
}

function render() {
  frame.innerHTML = [feed, feed, meal, profile][tab]() +
    `<nav aria-label="Разделы">${tabs.map((name, i) => command('tab:' + i, name, '',
      icon(icons[i]) + name, tab === i ? 'aria-current="page"' : '')).join('')}</nav>`;
  scaleText(frame);
  fit();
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
      votes[at[0]] = key;
      return move(1, key);
    case 'undo': delete votes[at[0]]; break;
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
    case 'review': at[0] = i; tab = 0; break;
    case 'font': font = i; break;
    case 'mine':
      return show('Мои команды', '<p>Вы пока не состоите в командах.</p>' +
        [...applied].map(k => {
          const [t, p] = k.split('.');
          return row('role:' + k, teams[t].positions[p].name, teams[t].name + ', на рассмотрении');
        }).join(''));
    case 'team': return teamSheet(i);
    case 'member': {
      const [t, m] = arg.split('.');
      const member = teams[t].members[m];
      if (member[2] !== undefined) return act('person:' + member[2]);
      return show(member[0], `${face(member, 'large')}<p class="byline">${member[1]}</p>`);
    }
    case 'role': return positionSheet(arg);
    case 'apply': applied.add(arg); break;
    case 'withdraw': applied.delete(arg); break;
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
  const target = Math.max(0, Math.min(decks[tab].length, at[tab] + step));
  const transform = 'translateY(-' + target * 100 + '%)';
  const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
  moving = true;
  if (!reduced) {
    if (vote) {
      const button = track.children[at[tab]].querySelector('.' + vote);
      await button.animate([{transform:'scale(1)'}, {transform:'scale(1.24)'}, {transform:'scale(1)'}],
        {duration: 160}).finished;
    }
    await track.animate([{transform: track.style.transform}, {transform}], {
      duration: target === at[tab] ? 200 : 290, easing: 'cubic-bezier(.2,.72,.24,1)'
    }).finished;
  }
  track.style.transform = transform;
  const match = vote === 'like' && at[tab] === 2;
  if (vote) {
    track.children[at[tab]].innerHTML = card(at[tab]);
    scaleText(track.children[at[tab]]);
  }
  track.children[at[tab]].inert = true;
  at[tab] = target;
  track.children[at[tab]].inert = false;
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
  const edge = (at[tab] === 0 && dy > 0) || (at[tab] === decks[tab].length && dy < 0);
  drag.dy = Math.max(-height, Math.min(height, edge ? dy / 6 : dy));
  drag.feed.querySelector('.track').style.transform =
    'translateY(' + (drag.dy - at[tab] * height) + 'px)';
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

addEventListener('resize', fit);
document.fonts.ready.then(fit);

let wheelTime = -Infinity;
frame.addEventListener('wheel', event => {
  if (!frame.querySelector('.track') || modal.open || event.ctrlKey) return;
  event.preventDefault();
  const elapsed = event.timeStamp - wheelTime;
  wheelTime = event.timeStamp;
  if (elapsed > 120 && !drag && event.deltaY) move(Math.sign(event.deltaY));
}, {passive: false});
document.addEventListener('keydown', event => {
  if (!frame.querySelector('.track') || modal.open || drag || event.repeat) return;
  if (event.key === 'ArrowDown') move(1);
  if (event.key === 'ArrowUp') move(-1);
});
reset();
