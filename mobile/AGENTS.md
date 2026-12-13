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
непрочитанных уведомлений, лента людей с LIKE/PASS, свайпом без ответа и экраном матча,
список матчей, чужой профиль с Telegram, удаление матча, блок и жалоба.
Дальше — уведомления, команды, обеды.

## 2. Стек

- Kotlin 2.4, Compose Multiplatform 1.11, AGP 9 (`com.android.kotlin.multiplatform.library`);
- Ktor client (OkHttp-движок на Android) + Auth (bearer) + kotlinx.serialization;
- Koin (DI и ViewModel), JetBrains navigation/lifecycle, Coil 3;
- тесты: kotlin.test, kotlinx-coroutines-test, Ktor MockEngine.

Только мультиплатформенные библиотеки. Не использовать Retrofit, Hilt, Glide,
Gson/Moshi. Версии — `gradle/libs.versions.toml`.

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
  `ReportRoute`) и онбординг — без неё. Новый экран
  вкладки добавляется в `HomeGraph`, корневой — ещё и в `MainTab`.
- Бейдж на вкладке «Профиль» — `GET /api/notifications/me/unread-count`, опрос раз в 60 с
  только пока приложение на экране (`LifecycleResumeEffect`), ошибки сохраняют прошлое
  значение. Иконки — векторы в `designsystem.WeezzyIcons` (без отдельной библиотеки).
- Лента (`PeopleFeedViewModel`): страницы `/api/recommendations` по 10, следующая
  подгружается, когда осталось ≤3 карточек; дубли по profileId отбрасываются.
  Backend записывает показ (cooldown) уже при выдаче страницы, поэтому большие страницы
  не запрашивать. Голос оптимистичный: карточка уходит сразу, кнопки заблокированы до
  ответа; сетевая/5xx ошибка возвращает карточку с ошибкой, 403/404/409 — профиль
  недоступен, карточка пропускается. Матч — по `matched` в ответе `POST /api/votes/{id}`,
  экран матча показывается поверх ленты до `onMatchHandled()`. Карточка показывает только
  общие навыки/интересы/цели из рекомендации; полный чужой профиль — этап 5.
  Свайп карточки в любую сторону — `skip()` без запроса: человек вернётся после
  cooldown показа (7 дней). Круглые кнопки: разбитое сердце — PASS (больше не
  показывать), сердце — LIKE. Фото листаются тапом по левой/правой половине, чтобы
  не конфликтовать со свайпом. Галерея — общий `ProfilePhotoGallery`.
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
   (2026-12-07). Проверка на устройстве ещё не выполнена.

Дальше по порядку:

6. Уведомления: `/api/notifications/me`, прочитать/прочитать все; вход в список —
   с экрана профиля (там бейдж), после прочтения обновлять счётчик бейджа.
7. Команды: мои команды (`/api/teams/me`), рекомендации команд
   (сессии/курсоры/показы — `docs/team-recommendations.md`), поиск объявлений,
   отклик на позицию, приглашения и отклики, создание команды/позиций/объявлений.
8. Экспресс-обеды: заявка на слот/локацию, статус подбора, продление,
   группа и чат (`/api/lunch/**`).
9. Аккаунт: удаление аккаунта, выход со всех устройств, скрытие профиля (HIDDEN),
   список заблокированных и разблокировка (`GET/DELETE /api/blocks`).

Отложено:

- Дизайн-проход: реальная палитра, типографика, иконки, анимации — после этапов
  3–5, правки только в `designsystem`.
- Мелкие UX-правки по фидбеку с устройства — копить списком и делать пачкой.
  Известно: компоновка ленты и навигации (этапы 3–4) — переделать в дизайн-проходе.
- Перевод ленты людей на сессии: backend готов (контракт — `docs/people-feed.md`,
  этап 11 — `docs/people-feed-roadmap.md`), ждём дизайн в `mobile/design/`.
  Решено: вертикальный скролл по одной карточке, как в TikTok: вниз — следующий
  человек, вверх — назад; кнопки «назад» нет, пролистывание вниз без ответа заменяет
  нынешний свайп-пропуск. Клиенту учесть: страница может прийти пустой посреди ленты —
  идти дальше, пока есть `nextCursor`; выдача страницы не показ, показы слать
  отдельно пачкой до 50 entryIds; 404 сессии — создать новую; `snapshotLimited`
  в конце ленты — предложить обновить; после удаления матча в карточке `myVote = PASS`.
- Push (FCM) — нужен backend-канал доставки; до этого — опрос уведомлений.
- Deep links для писем (App Links) — после появления домена.
- iOS-таргет — нужен Mac.
- Перед первым релизом обновить предрелизные версии из шаблона
  (`androidx-lifecycle 2.11.0-beta01`, `compose-material3 1.11.0-alpha07`) до стабильных.
