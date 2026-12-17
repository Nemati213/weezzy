# AGENTS.md — мобильный клиент Weezzy

Правила для `mobile/`. Общие правила работы агента (роль, без commit без просьбы,
не перетирать чужие правки, честно писать о непрогнанных тестах, краткий отчёт)
берутся из корневого [AGENTS.md](../AGENTS.md), раздел 5. Контракт API — backend
в корне репозитория, `openapi.json` и `docs/`.

## 1. О клиенте

Мобильное приложение Weezzy на Kotlin Multiplatform + Compose Multiplatform.
Сейчас собирается только Android; iOS планируется позже на том же `shared`.

Готово: каркас, дизайн-система с временной палитрой, auth (регистрация,
подтверждение email, вход, восстановление пароля, выход, хранение и refresh
токенов), онбординг из 6 шагов (о себе, фото, навыки, интересы, цели, активация)
экран своего профиля с редактированием разделов, нижняя навигация с бейджем
непрочитанных уведомлений, список уведомлений, лента людей с листанием вверх/вниз, LIKE/PASS, отменой голоса и экраном матча,
список матчей, чужой профиль с Telegram, удаление матча, блок и жалоба, push-уведомления (FCM).
Дальше — команды, обеды.

## 2. Стек

- Kotlin 2.4, Compose Multiplatform 1.11, AGP 9 (`com.android.kotlin.multiplatform.library`);
- Ktor client (OkHttp-движок на Android) + Auth (bearer) + kotlinx.serialization;
- Koin (DI и ViewModel), JetBrains navigation/lifecycle, Coil 3;
- тесты: kotlin.test, kotlinx-coroutines-test, Ktor MockEngine.

Только мультиплатформенные библиотеки. Не использовать Retrofit, Hilt, Glide,
Gson/Moshi. Версии — `gradle/libs.versions.toml`. Исключение — Firebase Messaging
(BoM + плагин google-services): только в `androidApp`, в `shared` его нет.

Почему так: структура и связка версий взяты из официального JetBrains
KMP-App-Template (AGP 9 требует разделения `androidApp` + KMP-библиотека `shared`).
Ktor/kotlinx.serialization/Coil 3 — стандарт KMP. Koin выбран как самый простой
DI в KMP (ошибки графа ловятся в рантайме — новые зависимости проверять запуском).
JetBrains Navigation/ViewModel выбраны вместо Decompose/Voyager/MVI-фреймворков,
чтобы не тянуть лишнюю архитектуру. Шифрование токенов своё (AES-GCM, ключ в
Android Keystore), потому что `EncryptedSharedPreferences` устарела.
Новую библиотеку добавлять только мультиплатформенную и с объяснением в отчёте.

## 3. Структура

- Отдельная Gradle-сборка со своим `settings.gradle.kts` и wrapper; в корневую
  сборку backend не подключается. Открывать в Android Studio папку `mobile/`.
- `shared` — KMP-библиотека: экраны, ViewModel, сеть, модели, DI.
  Код пишется в `shared/src/commonMain`; platform-specific — только в
  `androidMain`/`androidApp` и только при необходимости.
- `androidApp` — Android-приложение: `Application`, `Activity`, манифест, BuildConfig.
- Пакет `ru.itmo.nemat.weezzy`, по доменам, как на backend: `auth`, `profile`,
  `onboarding`, `main`, `notification`, `recommendation` (лента), `connection`
  (голоса, матчи, blocks), `moderation` (жалобы), `network`, `designsystem`, `di`.
  UI фичи — подпакет `ui`.
- `main.MainRoot` после входа проверяет `/api/onboarding/me`: профиль не ACTIVE/HIDDEN →
  мастер онбординга, иначе — граф вкладок `HomeGraph`. ViewModel уровня входа ключуются userId.
- Вкладки (`MainTab`: Люди, Команды, Обеды, Профиль) — плоские маршруты внутри
  `HomeGraph`, стартовая — `PeopleRoute`; переключение через `popUpTo<PeopleRoute>` с
  save/restoreState. Нижняя панель (`MainTabsScaffold`) видна только на корневых экранах
  вкладок; вложенные экраны (`EditSectionRoute`, `MatchesRoute`, `UserProfileRoute`,
  `ReportRoute`, `NotificationsRoute`) и онбординг — без неё. Новый экран
  вкладки добавляется в `HomeGraph`, корневой — ещё и в `MainTab`.
- Бейдж на вкладке «Профиль» — `GET /api/notifications/me/unread-count`, опрос раз в 60 с
  только пока приложение на экране (`LifecycleResumeEffect`), ошибки сохраняют прошлое
  значение. Успешные прочтения через `NotificationRepository` шлют `readEvents` (One/All):
  бейдж сразу уменьшается или обнуляется, ответ опроса, начатого до прочтения, отбрасывается.
  Уже прочитанное (`readAt`) повторно не отправляется. Тип уведомления — строка,
  payload — `JsonObject`, карточки `profile`/`team`/`location` необязательны.
  Иконки — векторы в `designsystem.WeezzyIcons` (без отдельной библиотеки).
- Лента (`PeopleFeedViewModel`) работает на сессиях `/api/recommendations/me/sessions`,
  страницы по 10. `FeedWindow` держит до 3 соседних страниц, позиция — `currentEntryId`
  (null — место после последней карточки: загрузка, ошибка или конец). Запас — больше
  3 карточек в каждую сторону; выгружается только страница, без которой запас сохраняется,
  иначе страницы грузились бы по кругу. Пустые страницы проходятся до null-курсора.
  Все загрузки идут одним циклом `load()` по состоянию, параллельных нет.
- `clientRequestId` новый на каждую ленту, при сетевой/5xx/429 ошибке повторяется тот же.
  404 страницы — сессия потеряна: загруженные карточки остаются, новая создаётся в их конце,
  при возврате на экран — сразу. Перед созданием отправляются показы и ждётся голос.
- Голос оптимистичный: карточка остаётся с `myVote`, лента переходит к следующей, кнопки
  заблокированы до ответа. Сетевая/5xx ошибка возвращает голос и карточку (если человек
  не ушёл дальше сам); 403/404/409 — карточка удаляется. Отмена оставляет на карточке.
  Листание голос не меняет. Матч — по `matched` в ответе голоса, экран матча поверх ленты
  до `onMatchHandled()`. При возврате на экран окно перечитывается: голоса, матчи и
  доступность могли измениться.
- Показы (`FeedImpressions`): экран сообщает `onCardVisible(entryId | null)`, показ — после
  1 секунды подряд. Отправка по 10, при уходе, возврате и перед новой сессией, до 50 в пачке
  одной сессии; временная ошибка — повтор, остальные — пачка отбрасывается.
- Экран ленты — `VerticalPager`: вверх — следующий, вниз — предыдущий, порог 17% высоты.
  Источник позиции — ViewModel: pager сообщает остановку через `onCardSettled`, а смену
  `currentEntryId` (голос, откат) анимирует сам. Карточку определять по ключу из
  `layoutInfo`, не по индексу: при догрузке назад индексы сдвигаются. `PagerState` не
  saveable и создаётся заново на сессию. Ключ последнего места содержит id последней
  карточки, чтобы после догрузки открывался новый человек, а не конец списка.
- Голос передаёт `entryId` карточки. Карточка без внутренней прокрутки помещается на экран;
  полное «о себе» и общие навыки/интересы/цели — в `WeezzyBottomSheet` по нажатию
  на имя. Фото листаются тапом по половинам, галерея — общий `ProfilePhotoGallery`.
  Для TalkBack на описании есть действия «Следующий/Предыдущий человек».
- Уведомления (`NotificationsScreen`): вход — кнопка «Уведомления · N» на экране профиля,
  N приходит из `MainTabsScaffold`. Страницы по 20, автоподгрузка по футеру, дубли по id
  отбрасываются, список перечитывается при каждом возврате. Тексты — `NotificationText.kt`
  (`text()`, `profileTarget()`): имена/команды/корпуса только из карточек ответа, payload —
  время, статусы, причины; неизвестный тип — «Новое уведомление». Нажатие отмечает
  прочитанным и открывает профиль, если есть карточка `profile` (кроме REPORT_DECISION;
  матч — с `matched=true`). Экранов команд/обедов ещё нет — такие уведомления только
  отмечаются. «Прочитать все» видна при непрочитанных в загруженном списке.
- Матчи (`MatchesScreen`): вход — кнопка «Матчи» в шапке ленты. `/api/matches` по 20,
  автоподгрузка по футеру списка, дубли по profileId отбрасываются; список обновляется при
  каждом возврате на экран (после удаления матча/блока). Экран матча ведёт в чужой профиль.
- Чужой профиль (`UserProfileScreen`, `UserProfileRoute(profileId, matched)`):
  `GET /api/profiles/{id}`; Telegram backend отдаёт только при матче, кнопка открывает
  `https://t.me/<ник>` через `LocalUriHandler`. Матч = флаг маршрута или наличие telegram.
  Навыков/интересов чужого профиля backend не отдаёт. Удаление матча и блок — с
  подтверждением (`WeezzyConfirmDialog`), после успеха экран закрывается; повторный
  unmatch (404) — успех. 404 профиля — «недоступен», 409 — профиль удалён.
- Жалоба (`ReportScreen`): причина из `ProfileReportReason`, комментарий до 1000,
  для OTHER обязателен; 409 — жалоба уже на рассмотрении (или профиль удалён).
- Редакторы разделов (`DetailsEditor`, `PhotosEditor`, `SignalsEditor`) общие для
  мастера и экрана редактирования; одноразовые события — флаг в state + `onXHandled()`.
- Платформенные зависимости (HTTP-движок, `TokenStorage`) передаются в `initKoin`
  через platform module (`androidPlatformModule`).
- Push (`notification.push`): `PushTokenProvider` — интерфейс токена, Android-реализация
  `FirebasePushTokenProvider` в `androidApp` (Koin-модуль из `WeezzyApp`). `PushRegistrar`
  (запуск в `WeezzyApp`) регистрирует токен на каждый переход в LoggedIn (вход,
  восстановление сессии) и в `onNewToken`, если сессия сохранена; при выходе
  `AuthRepository.logout` сначала шлёт DELETE (таймаут 5 с, ошибки не мешают выходу),
  после LoggedOut (выход или EXPIRED) локальный токен FCM удаляется — сервер уберёт
  старый по UNREGISTERED. Неудачная регистрация повторится при следующем запуске.
  `getToken`/`onNewToken` в Firebase 26 помечены устаревшими, но замена (`register`/
  `onRegistered`) выдаёт Installation ID, а не токен для HTTP v1 — оставлены с `@Suppress`.
- `PushEvents`: нажатие на push (extra `notificationId`, `MainActivity` singleTop,
  onCreate/onNewIntent) → `MainNavHost` открывает `NotificationsRoute` (не из онбординга);
  сообщение в foreground → `MainTabsViewModel` сразу перечитывает счётчик бейджа.
  Канал `weezzy_notifications` («Уведомления», IMPORTANCE_DEFAULT) создаётся в
  `WeezzyApp`, иконка — `ic_notification`. POST_NOTIFICATIONS (Android 13+) —
  `NotificationPermissionRequest` на корневых вкладках, один раз (флаг в SharedPreferences).

## 4. Правила

UI и дизайн:

- Дизайн-система — `designsystem`: `WeezzyTheme` (цвета, типографика, формы,
  `WeezzyTheme.spacing`) и компоненты `Weezzy*`. Экраны берут цвета, отступы и
  шрифты только из темы и компонентов, без хардкода значений.
- Палитра временная; визуальный стиль меняется в теме и компонентах, не в экранах.
- Тексты UI на русском. Ошибки backend переводятся в понятные сообщения
  (`AuthErrors`, `AppError.defaultMessage`), сырые английские message не показывать,
  кроме деталей санкций.

Код и стиль:

- Kotlin official code style (`kotlin.code.style=official`), отступ 4 пробела,
  trailing comma в многострочных списках, строки до ~100 символов.
- Без комментариев и KDoc без явной необходимости (как на backend).
- Именование: `XApi`, `XRepository`, `XViewModel`, `XUiState`, `XScreen`/`XEditor`,
  маршруты `XRoute`. DTO повторяют backend: `CreateXRequest`, `UpdateXRequest`,
  `XResponse`, поля — как в JSON backend.
- Один файл — одна фича: ViewModel, UiState и Composable экрана лежат вместе
  (`LoginScreen.kt`); общие DTO домена — `XDtos.kt`, валидация — `XInput.kt`.
- UiState — иммутабельный `data class`, обновление через `_state.update { it.copy() }`;
  наружу только `StateFlow`. Composable получает данные и колбэки, не репозиторий.
- Корутины только в `viewModelScope`; `CancellationException` не глотать
  (`apiCall` и `toAppError` уже пробрасывают её).
- Строки UI пока прямо в коде на русском; вынос в ресурсы — вместе с локализацией.
- Не использовать `!!` и голый `Exception` для ожидаемых ошибок — `Result`/`AppError`.

Архитектура экранов:

- Экран = `@Composable` + `ViewModel` со `StateFlow<XUiState>`; одноразовые
  переходы — полем состояния, которое экран обрабатывает в `LaunchedEffect` и сбрасывает.
- Сеть только через `XApi` → `XRepository`, результат — `Result<T>` через `apiCall`,
  ошибки — `AppError`. Валидация ввода повторяет ограничения backend DTO.
- Навигация — type-safe routes (`@Serializable`). Корень `App` переключает
  auth-граф и основную часть по `SessionState`.

Auth и сеть:

- `SessionManager` — единственный источник состояния сессии; токены хранятся
  через `TokenStorage` (Android — Keystore AES-GCM в SharedPreferences).
- Ktor Auth (bearer) делает refresh с ротацией один раз на группу параллельных 401;
  отказ refresh (401) завершает сессию как EXPIRED, сетевая ошибка сессию сохраняет.
  После login/logout вызывать `clearAuthTokens()`, чтобы сбросить кеш Ktor.
- Публичные auth-пути перечислены в `AuthPaths` и отправляются без токена.
  `sendWithoutRequest` видит относительный путь до `defaultRequest`.
- Фото: `uploads` → PUT по presigned URL отдельным `storage` HttpClient (без Bearer
  и `defaultRequest`, иначе S3 отклонит запрос) → `confirm`. Перед загрузкой картинка
  уменьшается до 1600 px и перекодируется в JPEG (EXIF/геометка не уходят);
  выбор фото — `expect fun rememberImagePicker`, Android — системный Photo Picker.
- Справочники skills/interests/goals загружаются целиком (страницы по 100) и
  кешируются в `ProfileRepository`; поиск по ним локальный. Повторное добавление (409)
  и удаление отсутствующего (404) считаются успехом. Удаление последнего пункта или
  фото backend переводит профиль в DRAFT — экран профиля предлагает дозаполнить.
- Telegram хранится как username без `@`/ссылки (`ProfileInput.normalizeTelegram`).
- Подтверждение email и сброс пароля пока через вставку ссылки из письма;
  deep links — после появления домена (App Links).
- DTO клиента совпадают с контрактом backend. Изменение API backend и клиента
  делать согласованно.

Тесты:

- `commonTest`, kotlin.test + `runTest`. Сеть — через `MockEngine`, подставленный в
  настоящий `createHttpClient`/`createStorageClient`, чтобы проверять реальные
  плагины (Auth, сериализация, ошибки). Хранилище токенов — `InMemoryTokenStorage`.
- Для нового Api/Repository покрывать: happy path, тело/заголовки запроса,
  ошибки backend (400/401/403/404/409) и сетевую ошибку; для валидации — границы
  длин как в backend DTO.
- Тесты ViewModel обязательны для каждого экрана с логикой: валидация без запроса,
  успех, ошибки backend → текст для пользователя, защита от двойного нажатия,
  одноразовые события (`onXHandled`), откаты оптимистичных изменений, таймеры.
  Шаблон — `runViewModelTest` + `TestApp`/`MockBackend` из `TestSupport.kt`:
  Main и MockEngine работают на одном тестовом диспетчере, поэтому
  `advanceUntilIdle()`/`runCurrent()`/`advanceTimeBy()` детерминированы.
  Примеры — `AuthViewModelsTest`, `ProfileViewModelsTest`.
- Compose UI-тесты — после дизайн-прохода, на 3–4 ключевых сценария (вход,
  онбординг, лайк). До этого экраны дополнительно проверяются на устройстве.

## 5. Сборка, запуск, тесты

```powershell
cd mobile
.\gradlew.bat :androidApp:assembleDebug
.\gradlew.bat :shared:testAndroidHostTest
```

- Нужен Android SDK: `mobile/local.properties` с `sdk.dir` (не коммитится,
  писать без BOM).
- Адрес API — `weezzy.apiBaseUrl`: Gradle-свойство (`-P`), иначе строка в
  `mobile/local.properties`, иначе `http://10.0.2.2:8080` (localhost хоста из эмулятора).
  Локально на этой машине в `local.properties` стоит `http://localhost:8081`.
  В PowerShell `-P` брать в кавычки: `"-Pweezzy.apiBaseUrl=http://localhost:8081"`.
- Cleartext HTTP разрешён только в debug и только для `10.0.2.2`, `localhost`,
  `127.0.0.1`. Телефон или эмулятор: `adb reverse tcp:<port> tcp:<port>` и адрес
  `localhost`. Для фото дополнительно `adb reverse tcp:9000 tcp:9000`: presigned URL
  MinIO указывают на `localhost:9000`, а подпись не позволяет подменить хост.
  Правила reverse стираются при каждом переподключении USB (Samsung переподключается
  сам) — держать запущенным `powershell -ExecutionPolicy Bypass -File
  mobile\scripts\adb-reverse.ps1 -Watch`, он восстанавливает 8081 и 9000.
- Локально skills и interests миграциями не засеяны (goals засеяны): без записей
  в каталоге онбординг не завершить. Тестовый набор для локальной базы
  (идемпотентно): `powershell -ExecutionPolicy Bypass -File scripts\local\seed-catalogs.ps1`.
- Тестовые люди для ленты (идемпотентно, нужен запущенный backend на 8081):
  `powershell -ExecutionPolicy Bypass -File scripts\local\seed-people.ps1 -TargetEmail <почта>`.
  Создаёт `botNN@weezzy.test` (пароль `weezzy-bot-123`) с фото и общими с целью
  сигналами (рекомендации требуют score > 0); первая половина ботов лайкает цель —
  её LIKE в ответ сразу даёт матч, а лайки ботов дают NEW_LIKE и бейдж.
- Локально письма не отправляются: ссылка подтверждения/сброса печатается
  в консоль `bootRun` (`Local verification email to … link=…`).
- Если 8080 занят, backend запускается с `"--args=--server.port=8081"`.
- При изменениях сети/auth запускать `:shared:testAndroidHostTest`; перед отчётом —
  `:androidApp:assembleDebug`.

## 6. Roadmap клиента

Работать по одному этапу, в конце этапа — сборка, `:shared:testAndroidHostTest`,
проверка на устройстве и отчёт. Перед этапом читать контроллеры/DTO backend
и `docs/`, клиентские DTO держать совпадающими с ними.

Готово:

1. Каркас KMP, дизайн-система (временная), auth, хранение/refresh токенов.
2. Онбординг (6 шагов) и свой профиль с редактированием разделов.
   Проверено на реальном устройстве (Samsung, 2026-12-05): регистрация,
   подтверждение email, вход, онбординг с загрузкой фото, активация.

3. Нижняя навигация: Люди, Команды, Обеды (заглушки `ComingSoonScreen`), Профиль
   с бейджем непрочитанных уведомлений; backend получил `unread-count` (2026-12-06).
4. Лента людей: карточка с фото, учёбой, о себе и общими навыками/интересами/целями,
   LIKE/PASS, экран матча; backend добавил `matched` в ответ голоса (2026-12-06).
   Этапы 3–4 проверены на устройстве (2026-12-07): работают, компоновка плохая —
   правится в дизайн-проходе.
5. Матчи и чужой профиль: список матчей, Telegram, удаление матча, блок, жалоба
   (2026-12-07). Проверено на устройстве (2026-12-18).
6. Лента людей на сессиях (этап 11 backend-roadmap, 2026-12-17): вертикальное листание
   вверх/вниз (голос не ставит и не меняет), отмена голоса, показы пачкой; старый
   `GET /api/recommendations` удалён. Проверено на эмуляторе и на телефоне
   (2026-12-18). Шаги — `docs/people-feed-roadmap.md`,
   контракт — `docs/people-feed.md`.

7. Уведомления (2026-12-18, проверено на эмуляторе): список `/api/notifications/me`,
   прочитать/прочитать все, вход с экрана профиля, бейдж обновляется сразу после
   прочтения. 7.0 (backend) — карточки `profile`/`team`/`location` в ответе;
   7.1 — Api/Repository и бейдж; 7.2 — экран, тексты по типам, переход в профиль.

Дальше по порядку:

**ПРИОРИТЕТ — push-уведомления (этапы 7.3–7.5), делать до команд.**
Без push уведомления бесполезны: человек узнаёт о лайке, только открыв приложение.

- 7.3 (backend, сделано 2026-12-19, НЕ закоммичено; полный suite — 1261 тест):
  V54 `push_devices`, POST/DELETE `/api/devices/me`, outbox NOTIFICATION_CREATED,
  отправка через FCM HTTP v1 или лог. Контракт — корневой AGENTS.md, «Уведомления».
  Локально по умолчанию `PUSH_PROVIDER=LOG`: push только пишется в лог backend.
- 7.4 (клиент, сделано 2026-12-19, НЕ закоммичено): Firebase-проект `weezzy-13d06`,
  `google-services.json` в `androidApp`; устройство описано в разделе 3 («Push»).
  Проверено: `:shared:testAndroidHostTest` — 163 теста (17 новых), `assembleDebug`;
  эмулятор Pixel_8 с Play, backend с LOG: после входа строка в `push_devices`,
  запрос разрешения на вкладках, интент с `notificationId` открывает список,
  выход удаляет устройство.
  На эмуляторе Google Play services старее, чем ждёт Firebase 26 (предупреждение
  в logcat), токен при этом выдаётся.
- 7.5 (живая проверка, пройдена 2026-12-20 на телефоне Galaxy A55, Android 16,
  backend с `PUSH_PROVIDER=FCM`): регистрация при восстановлении сессии и входе;
  push в фоне и при закрытом приложении; в foreground системного уведомления нет,
  бейдж обновился сразу; нажатие открывает «Уведомления»; после выхода устройство
  удалено и push не пришёл; после удаления приложения FCM отклонил токен и сервер
  удалил его. Ключ сервисного аккаунта — `C:\Users\nemat\secrets\` (вне репозитория).
  Эмулятор Pixel_8 для FCM не подошёл: после холодного старта перегружен
  обновлениями Play (ANR), старый снимок держит старую сборку.
- Решения: имя на заблокированном экране показываем; push по всем типам, кроме
  санкций (их шлёт email); лайки не схлопываем; TTL 1 день; tag = notificationId.

8. Команды: мои команды (`/api/teams/me`), рекомендации команд
   (сессии/курсоры/показы — `docs/team-recommendations.md`), поиск объявлений,
   отклик на позицию, приглашения и отклики, создание команды/позиций/объявлений.
9. Экспресс-обеды: заявка на слот/локацию, статус подбора, продление,
   группа и чат (`/api/lunch/**`).
10. Аккаунт: удаление аккаунта, выход со всех устройств, скрытие профиля (HIDDEN),
   список заблокированных и разблокировка (`GET/DELETE /api/blocks`).

Отложено:

- Дизайн-проход: реальная палитра, типографика, иконки, анимации — после этапов
  3–5, правки только в `designsystem`.
- Мелкие UX-правки по фидбеку с устройства — копить списком и делать пачкой.
  Известно: компоновка ленты и навигации (этапы 3–4) — переделать в дизайн-проходе.
- Deep links для писем (App Links) — после появления домена.
- iOS-таргет — нужен Mac.
- Перед первым релизом обновить предрелизные версии из шаблона
  (`androidx-lifecycle 2.11.0-beta01`, `compose-material3 1.11.0-alpha07`) до стабильных.
