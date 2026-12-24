# AGENTS.md

## 1. О проекте (Project Overview)

Weezzy - backend для внутреннего ITMO-сервиса нетворкинга, общения и поиска людей
в команду. По смыслу это не классический dating app, а платформа, где студент может
создать профиль, указать скиллы, интересы и цели, получать рекомендации людей,
голосовать за анкеты и получать матч при взаимном `LIKE`.

Основные возможности: auth с подтверждением email и refresh rotation, профили с
фотографиями и signals, рекомендации, votes/matches/blocks, moderation,
in-app и push-уведомления, email решений о санкциях через outbox, экспресс-обеды,
команды с позициями, объявлениями о наборе, приглашениями и откликами.
Onboarding контролирует активацию профиля. При удалении аккаунта персональные
данные удаляются, а обезличенный профиль сохраняется для целостности истории.

Backend находится в корне репозитория. Мобильный клиент — в `mobile/`
(Kotlin Multiplatform, пока только Android-таргет), правила — `mobile/AGENTS.md`.
Веб-фронта нет.

## 2. Технологический стек (Tech Stack)

- Java 21, Spring Boot 4.1, Gradle Kotlin DSL;
- Spring MVC, Validation, Security, Data JPA/Hibernate;
- PostgreSQL 17/pgvector и Flyway;
- Redis для auth rate limiting и отзыва access-токенов;
- Spring Mail, AWS SDK и MinIO/S3-compatible storage;
- FCM HTTP v1 через google-auth-library для push;
- JUnit 5, Spring Boot Test, MockMvc и Testcontainers.

Локальная инфраструктура:

- `docker-compose.yml` поднимает PostgreSQL, Redis, pgAdmin и MinIO;
- PostgreSQL локально доступен на `localhost:5433`;
- Redis локально доступен на `localhost:6380`;
- pgAdmin локально доступен на `http://localhost:5050`.
- MinIO S3 API локально доступен на `http://localhost:9000`;
- MinIO Console локально доступна на `http://localhost:9001`.

Redis используется для rate limiting auth-операций и отзыва access-токенов.
Он не является хранилищем бизнес-данных. Не расширять его использование без явной
задачи.

## 3. Архитектура и структура (Project Structure)

Production-код находится в `src/main/java/ru/itmo/nemat/weezzy`, тесты — в
`src/test/java`, конфигурация — в `src/main/resources`, Flyway SQL — в
`src/main/resources/db/migration`.

Ключевые домены: `user/security`, `profile/onboarding`, каталоги signals,
`recommendation`, `connection`, `team`, `location/lunch`, `moderation`,
`notification/outbox`, `storage` и `common`.

Архитектурный стиль:

- package-by-domain, а не раздельные глобальные пакеты `controller/service/repository`;
- внутри домена обычно есть `Entity`, `Repository`, `Service`, `Controller`, `dto`;
- для вложенных сущностей используются подпакеты, например `profile.skill`;
- контроллеры тонкие: HTTP, DTO, получение authenticated user, вызов service;
- бизнес-логика находится в service-классах;
- доступ к базе идет через Spring Data repositories;
- schema-first через Flyway: новые таблицы/индексы добавлять миграциями;
- Hibernate `ddl-auto=validate`, поэтому entity обязаны совпадать с миграциями;
- все user-owned действия должны брать user/profile из JWT, а не из request body.

### Мобильный клиент (`mobile/`)

Отдельная Gradle-сборка (KMP, пока Android), в корневую сборку не подключена.
Все правила, стек и команды клиента — в [mobile/AGENTS.md](mobile/AGENTS.md);
при работе в `mobile/` читать его. Изменения API backend согласовывать с клиентом.

## 4. Правила разработки и Code Style (Development Guidelines)

Java style:

- классы и records - `PascalCase`;
- методы, поля, переменные - `camelCase`;
- enum constants - `UPPER_SNAKE_CASE`;
- пакеты - lowercase, доменные: `skill.suggestion`, `connection.vote`;
- DTO records называются `CreateXRequest`, `UpdateXRequest`, `XResponse`;
- exception-классы называются по смыслу: `DuplicateSkillException`,
  `ProfileNotFoundException`;
- использовать constructor injection через `final` fields и Lombok
  `@RequiredArgsConstructor`;
- entity сейчас обычно используют Lombok `@Data`;
- даты в текущем проекте держать в `LocalDateTime`, чтобы не плодить разные типы;
- строки желательно держать до 85-90 символов, если это не ухудшает читаемость;
- не делать масштабный рефакторинг структуры без отдельного решения.

Spring/JPA rules:

- write operations помечать `@Transactional`;
- read-only operations помечать `@Transactional(readOnly = true)`;
- связи entity оформлять явно: `@ManyToOne`, `@OneToOne`, `@JoinColumn`;
- для many-to-many связей сейчас используются отдельные join entity:
  `ProfileSkill`, `ProfileInterest`, `ProfileGoal`;
- composite keys оформлены через id-классы (`ProfileVoteId`, `ProfileMatchId`);
- не полагаться на Hibernate auto-DDL, все изменения схемы делать через Flyway;
- для новых lookup/search полей сразу думать про индекс.

Security rules:

- без JWT доступны register, login, refresh, подтверждение/повторная отправка email,
  восстановление пароля, health probes и Swagger/OpenAPI; точный список задан в
  `SecurityConfig`;
- остальные endpoints требуют authentication;
- текущий user берется через `@AuthenticationPrincipal JwtAuthenticatedUser`;
- user-owned endpoints должны быть вида `/me`, например `/api/profiles/me`;
- не принимать `userId` или `sourceProfileId` из body/path там, где это текущий user;
- access-токены через Redis отзывают только санкция и удаление аккаунта; logout,
  logout-all и сброс пароля отзывают refresh-сессии, а выданный access-токен действует
  до истечения (15 минут);
- endpoints под `/api/admin/**` требуют роль `ADMIN`; отдельные операции управления
  каталогами вне этого префикса также требуют `ADMIN`, согласно `SecurityConfig`.

Error handling:

- использовать кастомные exceptions, наследованные от:
  `NotFoundException`, `ConflictException`, `BadRequestException`,
  `ForbiddenException`;
- не кидать голый `RuntimeException` для ожидаемых бизнес-ошибок;
- HTTP errors централизованы в `ApiExceptionHandler`;
- validation errors идут через Bean Validation annotations и возвращают `400`;
- duplicates обычно возвращают `409 Conflict`;
- missing entities обычно возвращают `404 Not Found`.

Testing rules:

- для controller/integration tests использовать `@SpringBootTest` + `@AutoConfigureMockMvc`;
- для БД использовать Testcontainers PostgreSQL;
- helper `AuthenticatedTestUser` использовать для регистрации тестового user,
  получения JWT и авторизации MockMvc-запросов;
- тесты должны проверять happy path, validation, auth required, not found/conflict;
- при изменении security обязательно добавлять/обновлять проверки `401`;
- при изменении миграций запускать полный `.\gradlew.bat test`;
- полный тестовый прогон требует запущенный Docker Desktop.

Команды:

```powershell
docker compose up -d
.\gradlew.bat bootRun
.\gradlew.bat compileTestJava --console=plain
.\gradlew.bat test --rerun-tasks --console=plain
```

## 5. Инструкция для AI-агента (Agent Workflow / Rules)

- Твоя роль: Senior Developer. Я делегирую тебе задачи, чтобы ускорить разработку.
- Не ломай существующую логику. Если нужно сделать масштабный рефакторинг - сначала
  спроси разрешения.
- Пиши чистый, читаемый код. Не добавляй комментарии и JavaDoc без явной
  необходимости или прямой просьбы.
- Если в задаче не указано иное, старайся переиспользовать уже существующие в проекте
  helpers, DTO, services, repositories и patterns, не пиши велосипеды.
- Отвечай по делу, без лишней воды. Давай сразу рабочий код.
- Перед правками сначала посмотри релевантные файлы и текущий `git status`.
- Не перетирай пользовательские незакоммиченные изменения.
- Используй `apply_patch` для ручных правок файлов.
- Не коммить изменения без прямой просьбы.
- Если задача затрагивает API, обнови или добавь тесты.
- Если тесты нельзя прогнать из-за Docker/окружения, честно напиши причину.
- Эмулятор Android запускай, только когда я прямо об этом скажу. Без этого хватает
  тестов и сборки, а в отчёте напиши, что вживую не проверено.
- В финальном ответе кратко перечисли, что изменилось, и какие проверки прошли.

## 6. Актуальный snapshot backend

### Экспресс-обеды

- MVP закрыт: заявки, matching, продления, lifecycle групп, временный REST-чат
  и cleanup работают. Не дублировать этот flow новыми задачами.
- Matching: точная корзина `location_id + time_slot`, группы по 3–4 человека,
  менее чем за 5 минут допустимы пары. Соседние слоты — только после согласия
  на продление. Совместимость, санкции и blocks перепроверяются в транзакции.
- Фоновые операции идемпотентны: advisory lock для корзин, `SKIP LOCKED` для
  lifecycle/cleanup; события идут через transactional outbox.
  Системная отмена сохраняет membership, eligible-заявки возвращает в SEARCHING,
  остальные переводит в EXPIRED.
- `/api/lunch/groups/me` и `/messages` доступны current membership ACTIVE группы.
  Чат: POST идемпотентен по clientMessageId, GET использует before/after,
  сообщения идут хронологически. После COMPLETED/CANCELLED чат недоступен.
- Контакты не раскрываются. После встречи используется обычный LIKE и ProfileMatch.
  Параметры — `app.lunch`, retention/cleanup — `app.lunch.chat`.
  Воркеры публикуют Micrometer метрики; гонки и cleanup покрыты интеграционными тестами.

### Команды, позиции и набор

- Команда имеет обязательную текстовую цель `Team.purpose`.
  Создание атомарно добавляет автора из JWT владельцем и участником:
  `ownerPositionName` задаёт его занятую позицию capacity=1.
- PUT `/api/teams/{teamId}` меняет name/purpose/description (полная замена).
  Только владелец активной команды с активным профилем; архив и неактивный
  профиль — 409. Владелец, статус и состав через body не меняются.
  Поиск объявлений и открытые сессии рекомендаций сразу видят новые данные.
  Уведомлений участникам об изменении в MVP нет.
- GET `/api/teams/me?status=&page=&size=` — мои членства (владелец и участник),
  сортировка joinedAt DESC. Карточка без участников и контактов: команда,
  флаг owner, моя позиция, memberCount, remainingSlotsCount (сумма capacity
  минус участники). Неактивность своего профиля или владельца не скрывает
  членство. Пакетная загрузка: число SQL не зависит от числа команд.
- `TeamPosition` принадлежит команде: название, описание, capacity и Skill.
  Каждый участник обязан иметь одну позицию своей команды, включая основателя.
  Это обеспечено и схемой БД. Права владельца не заменяют профессиональную роль.
- Позиции можно создавать, читать и редактировать через
  `/api/teams/{teamId}/positions`. Изменения — владельцу активной команды
  с активным профилем; capacity нельзя уменьшить ниже занятого количества.
- `TeamRequest` — объявление; `TeamRequestPosition` связывает его с существующей
  позицией команды. Несколько объявлений могут публиковать одну позицию.
  Ссылка остаётся после заполнения; свободные места вычисляются по участникам.
- Объявления: создание и список владельца — `/api/teams/{teamId}/requests[/me]`;
  карточка/редактирование — `/api/team-requests/{requestId}`, закрытие — `/close`.
  Редактируются title/description/deadline, ссылки на позиции сохраняются.
  Закрытие идемпотентно и не удаляет позиции/состав; дедлайн сам статус не меняет.
- Поиск `GET /api/team-requests`: query до 200 символов, skillIds до 20,
  sort=NEWEST/DEADLINE_ASC, page/size. Текст ищется без учёта регистра в объявлении,
  названии/цели команды и свободной позиции; LIKE-символы экранируются.
  Текст позиции и все искомые навыки должны совпасть на одной свободной позиции.
- Поиск возвращает OPEN объявления с будущим дедлайном и местами, исключая свои
  команды. Общий TeamVisibility учитывает активность команды/владельца, аккаунт,
  членство владельца, санкции и blocks. Фильтрация/count — в БД до пагинации.
  Подстроковый поиск пока без отдельного индекса.
- `TeamInvitation` адресуется позиции команды: inviteeProfileId + positionId.
  Создаёт владелец, принимает/отклоняет получатель, отменяет отправитель.
  Входящие — `/api/team-invitations/me`, по умолчанию доступные PENDING.
- `TeamApplication` — отклик на позицию объявления. Автор отправляет/отзывает,
  владелец принимает/отклоняет. API и DTO: `docs/team-applications.md`.
  positionId отклика — ID TeamRequestPosition; teamPositionId — ID TeamPosition.
  teamName и positionName есть в ответе и для архивной или скрытой команды.
- Оба принятия используют `TeamMemberService.ensureCanJoin/add`: проверяются
  активность, санкции, blocks владельца/кандидата, отсутствие участия и место.
  Отклик дополнительно требует OPEN объявления с будущим дедлайном.
  Участник с позицией, решение и outbox сохраняются атомарно.
  Повтор того же решения идемпотентен; другое решение возвращает conflict.
- Вместимость общая для всех объявлений, приглашений и откликов позиции.
  PENDING не резервирует места. Выход/исключение освобождает место;
  повтор старого ACCEPTED не восстанавливает участие.
- Порядок блокировок: accounts по ID, profiles по ID, team, затем
  request/application либо invitation. Изменение capacity тоже блокирует team.
  Использовать TeamAccessService, ProfileService, AccountProfileLockService,
  TeamPositionService и TeamRequestService; не обращаться из команд к ProfileRepository.
- Выход/исключение: DELETE `/api/teams/{teamId}/members/me` или `/{profileId}`.
  Владелец не удаляет себя. Blocks/неактивный профиль не мешают, санкции действуют.
  Исключение отменяет pending приглашения кандидату.
- Архивирование `POST /api/teams/{teamId}/archive` идемпотентно, сохраняет историю
  и состав, отменяет pending приглашения, запрещает вступления/изменения.
  Отзыв/отклонение отклика доступны после закрытия, дедлайна и архива.
  Владелец может читать историю/закрывать объявления при неактивном профиле
  или архивной команде, если его аккаунт не под санкциями.
- Карточки показывают доступных участников и их позиции, без Telegram/email/user ID.
  Уведомления приглашений/откликов идут через outbox с дедупликацией и проверкой
  доступности/актуальности. Решения могут доставляться после закрытия/дедлайна,
  отклонение и отзыв — после архива; payload без контактов.

### Юзернеймы

- `Profile.username` (V55, пакет `profile.username`): латиница, цифры и `_`, 3–20
  символов. Регистр сохраняется, уникальность — по индексу LOWER(username).
  Служебные имена (Usernames) запрещены без учёта регистра и `_`.
- Поле необязательно в POST `/api/profiles`: без него ник генерируется (`user_` + 12 hex),
  как и для профилей до V55. Ник обязателен у всех, кроме DELETED; удаление его стирает.
- PATCH `/api/profiles/me` {username}: не чаще раза в 30 дней
  (`app.profile.username.change-cooldown`), первая смена после создания свободна,
  тот же ник — no-op. Занятый, служебный или ранняя смена — 409, формат — 400.
  Гонка за ник закрыта уникальным индексом и тоже даёт 409.
- GET `/api/profiles/username-availability?username=` — {username, available}; свой ник
  считается доступным. GET `/api/profiles/by-username/{username}` — точный поиск без
  учёта регистра: только ACTIVE, без санкций и blocks, иначе одинаковый 404.
  Символ `@` в API не передаётся.
- GET `/api/profiles/{id}` и `/by-username/{username}` отдают `myVote` (LIKE/PASS) — голос
  смотрящего; без голоса поля нет. Чужой голос так не раскрывать.
- Ник есть в ProfileResponse и TeamMemberResponse. Telegram ником не подставлять:
  он раскрывается только после матча.
- Клиент готов (2026-12-23): поле с проверкой, ник в профилях, поиск — `mobile/AGENTS.md`.
  Он разбирает message 409 («Username can be changed again at», «Username is not
  available»): менять эти тексты вместе с `ProfileErrors.username`.

### Уведомления

- Push закрыт и в main: backend (V54), клиент и живая проверка с FCM на телефоне.
  Детали клиента — `mobile/AGENTS.md`, раздел 6.
- В БД payload хранит только ID, имён и контактов нет. GET списка и PATCH `/read`
  добавляют карточки при чтении (NotificationDetailsService): `profile` (profileId,
  displayName, аватар), `team` (команда и TeamPosition), `location` (корпус обеда).
- profile — второй участник: кто лайкнул, матч, цель жалобы, автор отклика
  (RECEIVED/WITHDRAWN), получатель приглашения (ACCEPTED/DECLINED). Удалённые,
  под санкциями и blocks в любую сторону — null, уведомление остаётся.
  Загрузка пакетная: число SQL на страницу не зависит от числа уведомлений.
- Push (V54, пакет `notification.push`): устройства — POST/DELETE `/api/devices/me`
  {token, platform ANDROID|IOS}, 204. Токен уникален и переходит к последнему
  зарегистрировавшему, до 10 устройств на пользователя (старые удаляются).
  Отзыв всех сессий (logout-all, сброс пароля, санкция) и удаление аккаунта
  удаляют устройства.
- NotificationService.create публикует outbox NOTIFICATION_CREATED (кроме
  ADMIN_SANCTION/ADMIN_SANCTION_REVOKED — их доставляет email). Обработчик пропускает
  прочитанные, аккаунты под санкцией и лайк/матч без доступной карточки profile.
  Текст — PushMessageFactory по карточкам, tag = notificationId (повтор заменяет push
  на устройстве), data: notificationId, type. UNREGISTERED или 404 удаляет токен,
  400 — пропуск, остальные ошибки (429/5xx/401) — PushDeliveryException и повтор outbox
  после попытки на всех устройствах. Исключение откатывает транзакцию, включая удаление
  протухших токенов: они удалятся при повторе.
- Отправитель `app.push.provider`: LOG (по умолчанию, лог) или FCM — HTTP v1 через
  google-auth-library, ключ сервисного аккаунта из FIREBASE_CREDENTIALS_FILE
  (секрет, не в репозитории), project id из FIREBASE_PROJECT_ID, а если он пуст — из ключа.
  Production по умолчанию FCM. Android channel_id — `weezzy_notifications`.

### Санкции и проверки

- HMAC нормализованного email сохраняется в санкции и препятствует обходу бана
  через удаление/регистрацию. Production требует стабильный SANCTION_EMAIL_HMAC_KEY
  от 32 байт; замена ломает поиск старых fingerprints.
- Email назначения/отзыва санкций: outbox, SMTP в production, логирование local,
  retry при ошибках, пропуск удалённых адресатов. In-app inbox при бане недоступен.
  Реальный production SMTP ещё не проверен; exactly-once доставки не обещать.
- Последний полный прогон: 1295 тестов, без ошибок и пропусков
  (после названий команды и позиции в откликах, V55). Нагрузочный volumeTest
  (тег volume) исключён из `test` и запускается `.\gradlew.bat volumeTest`.
  Покрыты API, миграции, rollback/outbox, вместимость и конкурентные вступления.
  Тестовой JVM выделен heap 1 ГБ. Тесты запускать после логического блока,
  при миграциях — полный suite.

## 7. Рекомендации команд (закрыто)

Статус: MVP завершён 2026-11-17, все 14 этапов закрыты, финальный suite — 996 тестов.
Контракт с DTO, ошибками и краевыми случаями —
[docs/team-recommendations.md](docs/team-recommendations.md), история этапов —
[docs/team-recommendations-roadmap.md](docs/team-recommendations-roadmap.md).
Изменения поведения отражать в контракте.
Клиент переносится по [docs/team-feed-client-roadmap.md](docs/team-feed-client-roadmap.md):
этапы 1–7 из 8 готовы и проверены на эмуляторе (2026-12-25), осталась проверка на телефоне.

### Продуктовые правила

- Человеку рекомендуются команды через их OPEN объявления TeamRequest. Видимость —
  общий TeamVisibility: будущий дедлайн, свободные места, санкции/blocks, без команд,
  где пользователь уже участник.
- Одна команда — одна запись сессии. Позиции объявлений объединяются без повторов
  TeamPosition; для повторяющейся позиции берётся объявление с ближайшим будущим
  дедлайном, затем новизна и UUID. Каждая опция хранит TeamRequestPosition для отклика.
- Ранжирование мягкое (TeamPositionRanker): число общих Skill, затем доля навыков
  позиции, покрытая профилем. Лишние навыки не штрафуются, пустой набор — недостаток
  данных. Нулевые совпадения остаются в ленте, порогов и процентов нет. Число
  позиций/объявлений/мест бонуса не даёт. Первая ранжированная позиция — главная.
- Карточка: команда и цель, главная позиция с объяснением (совпавшие и остальные
  навыки), позиции, доступные участники (profileId, имя, фото, позиция), без контактов.
- Вступление — только существующий путь TeamApplication → решение владельца →
  TeamMemberService. Место повторно проверяется при отклике и принятии.
- PENDING отклик исключает ту же TeamPosition через любое объявление. После DECLINED —
  жёсткий запрет повторного отклика на ту же TeamPosition на
  `app.team.application.reapplication-cooldown` (24h) от последнего отказа: и в отборе,
  и в TeamApplicationService.send (409, ровно на границе разрешено). WITHDRAWN
  и повторный decline срок не меняют; приглашения и другие позиции не затрагиваются.
- LIKE/PASS, скрытия, избранное, enum ролей, семантика целей и ML — вне MVP.

### Сессии, показы и cooldown

- Сессия в PostgreSQL (V51): владелец и упорядоченные UUID команд, без копий карточек;
  Redis не расширять. TTL 24 ч, до 10 активных (новая вытесняет старые), повтор
  clientRequestId возвращает ту же сессию, иной pageSize — 409, истёкшая/чужая — 404.
- API: POST/GET `/api/team-recommendations/me/sessions[/{sessionId}?cursor]`,
  POST `/{sessionId}/impressions` (1–50 различных entryIds, пакет проверяется целиком).
  pageSize 20 (1–50), `Cache-Control: no-store, private`, владелец только из JWT.
- Порядок фиксирован целиком, окна не сдвигаются: недоступные карточки пропускаются,
  пустые окна сохраняют курсоры. Данные и доступность проверяются при каждом чтении.
  Новые команды попадают только в новую сессию.
- Выдача страницы — не показ. Показ — фактическое появление на экране, идемпотентно
  один раз за сессию. История показов хранится 30 дней.
- Мягкий cooldown 3 дня: в новой сессии сначала команды вне cooldown, включая нулевые
  совпадения, затем остальные по lastShownAt ASC. В одной сессии повторов нет.
- Cleanup: истёкшие сессии и история старше retention пакетами 5000 × 20 каждые
  15 минут, SKIP LOCKED. Настройки — `app.team-recommendation.cleanup`.

### Технические инварианты

- Создание сессии — TeamRecommendationSessionCreator в REPEATABLE_READ; создатели
  сериализуются через `UPDATE users SET id=id`, до трёх попыток при конфликте.
  Обычный SELECT FOR UPDATE не обновляет RR-снимок — не заменять им этот протокол
  без проверки конкурентных сценариев.
- Показ блокирует аккаунт, сессию, затем команды по UUID; перед новым показом также
  `UPDATE users SET id=id`, чтобы ожидающий создатель повторил транзакцию с актуальной
  историей. История обновляется монотонно через GREATEST.
- Порядок строится компактно (TeamRecommendationOrderService): порции по 500,
  JDBC batch вставки ordinal, без графов карточек. Карточки собираются пакетно
  порциями до 50; при изменении вложенных DTO проверять число SQL на страницу и N+1.
- Известное ограничение: квадратичный отбор порциями при создании (~0,8 с на 3000
  команд), описан в контракте. Страница дважды вызывает ensureAccessAllowed
  (PageService и TeamRecommendationService.findForUser) — лишний запрос, некритично.

## 8. Остальные отложенные задачи

Новые блоки ведутся по образцу: контракт и roadmap в `docs/`, один этап за проход
с отчётом, между этапами целевые тесты, полный suite и коммиты — в конце блока.

Без порядка:

- Рекомендации кандидатов владельцу команды.
- Структурированные типы целей.
- Удаление позиций и перевод участников между позициями.
- Постоянные общие чаты как отдельный продуктовый сценарий.
- Проверка реальной доставки email через production SMTP.

## 9. Лента людей с листанием назад (закрыта)

Статус: все 11 этапов в main (2026-12-18), клиент проверен на эмуляторе и телефоне;
полный suite этапа 10 — 1256 тестов. Старый `GET /api/recommendations` удалён.
Контракт — [docs/people-feed.md](docs/people-feed.md), этапы —
[docs/people-feed-roadmap.md](docs/people-feed-roadmap.md). Таблицы и код отдельные
от рекомендаций команд, блок команд не рефакторить.

- API: POST `/api/recommendations/me/sessions` (201, повтор ключа — 200, Location,
  первая страница), GET `/{sessionId}?cursor`, POST `/{sessionId}/impressions`.
  Владелец только из JWT, чужая сессия — 404, санкция — 403,
  `Cache-Control: no-store, private`. pageSize по умолчанию 20, фильтр необязателен.
- Сессия (V53): снимок до 1000 профилей одним SQL RecommendationRankingRepository,
  TTL 24 ч, до 10 активных на профиль, иной фильтр/pageSize — 409.
  Настройки — `app.recommendation.session`.
- Создание в REPEATABLE_READ, владелец сериализуется через `UPDATE profiles SET id = id`;
  обычным SELECT FOR UPDATE этот протокол не заменять. Удаление аккаунта стирает
  сессии владельца через ProfileDeletionService.
- Страница: порядок фиксирован, карточка с myVote/matched собирается заново. Голос
  и cooldown карточку в сессии не скрывают; неактивные, забаненные и заблокированные
  пропускаются без сдвига окон. Не более 12 SQL на страницу.
- Cooldown показов жёсткий, 7 дней, только при создании сессии; выдача страницы
  показом не считается. Показы: блокировки serializeOwner → сессия → запись, один SQL
  с GREATEST. Профили целей не блокировать: иначе показы ждут чужие голоса.
- Cleanup — `app.recommendation.cleanup`: 5000 × 20 каждые 15 минут, retention 7 дней
  (не меньше cooldown), SKIP LOCKED; в Gradle-тестах расписание отключено.
- Снятие голоса: `DELETE /api/votes/{targetProfileId}` — идемпотентный 204, матч
  снимается без уведомления, встречный голос остаётся. NEW_LIKE/NEW_MATCH по паре
  не повторяются 15 дней (`app.notification.pair-dedup-window`, V52).
- Сквозные сценарии — PeopleFeedScenarioTests; объём — PeopleFeedVolumeTests
  (volumeTest, 20 000 профилей: создание ~0,3 с, страница ~50–130 мс).
- Клиент: вертикальное листание по одной карточке (вверх — следующий, вниз —
  предыдущий), листание голос не ставит, после голоса лента идёт дальше, на оценённой
  карточке — кнопка отмены, показы пачкой. Детали и дизайн-проход — `mobile/AGENTS.md`.
