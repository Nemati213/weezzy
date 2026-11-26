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
токенов), главная-заглушка. Дальше — onboarding/профиль и основные разделы.

## 2. Стек

- Kotlin 2.4, Compose Multiplatform 1.11, AGP 9 (`com.android.kotlin.multiplatform.library`);
- Ktor client (OkHttp-движок на Android) + Auth (bearer) + kotlinx.serialization;
- Koin (DI и ViewModel), JetBrains navigation/lifecycle, Coil 3;
- тесты: kotlin.test, kotlinx-coroutines-test, Ktor MockEngine.

Только мультиплатформенные библиотеки. Не использовать Retrofit, Hilt, Glide,
Gson/Moshi. Версии — `gradle/libs.versions.toml`.

## 3. Структура

- Отдельная Gradle-сборка со своим `settings.gradle.kts` и wrapper; в корневую
  сборку backend не подключается. Открывать в Android Studio папку `mobile/`.
- `shared` — KMP-библиотека: экраны, ViewModel, сеть, модели, DI.
  Код пишется в `shared/src/commonMain`; platform-specific — только в
  `androidMain`/`androidApp` и только при необходимости.
- `androidApp` — Android-приложение: `Application`, `Activity`, манифест, BuildConfig.
- Пакет `ru.itmo.nemat.weezzy`, по доменам, как на backend: `auth`, `home`,
  `network`, `designsystem`, `di`. UI фичи — подпакет `ui`.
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
- Подтверждение email и сброс пароля пока через вставку ссылки из письма;
  deep links — после появления домена (App Links).
- DTO клиента совпадают с контрактом backend. Изменение API backend и клиента
  делать согласованно.

## 5. Сборка, запуск, тесты

```powershell
cd mobile
.\gradlew.bat :androidApp:assembleDebug
.\gradlew.bat :shared:testAndroidHostTest
```

- Нужен Android SDK: `mobile/local.properties` с `sdk.dir` (не коммитится,
  писать без BOM).
- Адрес API — Gradle-свойство `weezzy.apiBaseUrl`, по умолчанию
  `http://10.0.2.2:8080` (localhost хоста из эмулятора). В PowerShell аргумент
  брать в кавычки: `"-Pweezzy.apiBaseUrl=http://localhost:8081"`.
- Cleartext HTTP разрешён только в debug и только для `10.0.2.2`, `localhost`,
  `127.0.0.1`. Телефон по USB: `adb reverse tcp:<port> tcp:<port>` и адрес `localhost`.
- Локально письма не отправляются: ссылка подтверждения/сброса печатается
  в консоль `bootRun` (`Local verification email to … link=…`).
- Если 8080 занят, backend запускается с `"--args=--server.port=8081"`.
- При изменениях сети/auth запускать `:shared:testAndroidHostTest`; перед отчётом —
  `:androidApp:assembleDebug`.
