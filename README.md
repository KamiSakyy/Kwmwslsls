# TSUYU Android

Нативное Android-приложение на Java и XML: тёмная витрина сериалов, дорам, аниме и фильмов, адаптивный каталог и поиск, локальная коллекция/история, встроенный плеер Media3 и офлайн-загрузки.

## Требования

- JDK 17
- Android SDK Platform 36 и Build Tools 36.0.0
- Gradle Wrapper (Gradle 9.6.0) и Android Gradle Plugin 9.5.3

```bash
cd android
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
# Из корня репозитория: тест JS-перехватчика (Node.js)
cd ..
node scripts/test_stream_sniffer.js
```

Debug-вариант получает application ID suffix `.debug`; release использует постоянный package `ru.kwmwslsls.tsuyu`. Минимальная поддерживаемая версия Android — 7.0 (API 24), целевая — API 36.

## Интерфейс и библиотеки

- Java/XML, Material 3 (Material 1.14.0), AppCompat 1.8.0, AndroidX Core 1.18.0, RecyclerView 1.4.0; WebKit 1.17.1 и DynamicAnimation 1.1.0.
- Media3 1.11.1 (ExoPlayer, UI, HLS, DASH, offline download/cache), Glide 5.0.7 (кэш изображений и crossfade), OkHttp 4.12.1 (HTTPS, таймауты, заголовки).
- `values-sw600dp`, `values-sw840dp`, `values-land`: адаптивные отступы, высота hero, размер карточек, 2–6 колонок каталога, отдельная landscape-разметка плеера. Плеер меняет соотношение сторон и разделяет видео/панель на широких экранах.
- Ресурсы `values-night`, `animator`, `anim` и `transition`; ripple и spring-анимации, Material-карточки, переход с общим постером, `WindowInsetsControllerCompat` для edge-to-edge и полноэкранного режима. Системное отключение анимаций учитывается.
- XML-лента в духе VK Видео (1 декабря 2026): более крупные 16:9 превью, плотная сетка, квадратные аватары, приглушённые вторичные элементы, акцентный синий, управление только по необходимости. Это самостоятельный дизайн, не официальное приложение VK.

## Каталог и плеер

В `android/app/src/main/assets/catalog.json` находится офлайн seed-каталог из 39 тайтлов. В профиле можно указать HTTPS base URL совместимого сайта для live API. Если API не отвечает, сохраняется локальный каталог. Каталог использует `RecyclerView`/`ListAdapter` с `DiffUtil` и поддерживает сортировку, категории, поиск и обновление.

Embed/iframe ссылки открываются в WebView. При наличии доступного HTTPS-потока в iframe:

1. WebKit внедряет скрипт в начале документа (в том числе в iframe); `fetch`, XHR, `video.src`, DOM и события воспроизведения наблюдаются через `JavascriptInterface`.
2. Android `WebViewClient.shouldInterceptRequest` дополнительно наблюдает сетевые запросы и сохраняет Referer/Origin/User-Agent; наблюдение не изменяет и не блокирует обычные запросы провайдера.
3. Предпочтение отдаётся HLS/DASH-манифестам и плейлистам, затем MP4/WebM/MKV. Для наблюдаемых сегментов можно проверить соседние манифесты на том же HTTPS-источнике; HTML и одиночные сегменты не выдаются за готовый файл.
4. Найденный поток можно скачать или открыть в нативном Media3-плеере. Для adaptive-потоков доступны звук/качество через Media3; для iframe они также могут зависеть от меню самого провайдера.

Офлайн использует `DownloadManager` с живым listener, уведомлениями, паузой/возобновлением, удалением и кешем `LeastRecentlyUsedCacheEvictor` (4 ГиБ). Заголовки сохраняются в метаданных загрузки и восстанавливаются при перезапуске. Доступные прямые HTTPS MP4/HLS/DASH также можно скачать напрямую. Нельзя скачивать DRM/EME, `blob:`/MSE без доступного HTTPS-манифеста, отдельные сегменты или HTML. Подписанные URL могут истечь; источник может закрыть доступ, требовать авторизацию или блокировать cross-origin-запросы. Обход защиты и загрузка защищённого контента не реализованы.

## Локальная release-подпись

Ключ создаётся на этой машине и не помещается в Git или GitHub Actions secrets:

```bash
./scripts/create-signing-key.sh
./scripts/build-release.sh 1.0
```

Скрипт создаёт PKCS#12 ключ в `android/keystore/` и локальные учётные данные в `.local/tsuyu-signing.env`, затем выполняет minified `assembleRelease`, проверяет APK подписью `apksigner` и ограничение размера 5,000,000 байт. Сохраните оба файла ключа в резервной копии: без того же ключа Android не установит следующие версии как обновление.

Версия `1.0` соответствует `versionCode 100`; следующая — `1.1` / `110`, затем `1.2` / `120`. После `1.9` следующий релиз — `2.0`. Для автоматического перехода используйте `scripts/release_version.py`. `scripts/build-release.sh` берёт следующий номер из последнего git-тега `vX.Y`, если такой тег есть.

В `handoff/` release-скрипт создаёт APK и ZIP с исходниками, тем же APK и локальной подписью для дальнейших обновлений. ZIP содержит закрытый ключ и пароль в локальном конфигурационном файле — не публикуйте его и не добавляйте в репозиторий.

## GitHub Actions

`.github/workflows/android.yml` проверяет версионирование и собирает minified release APK. Приватный локальный release-ключ не загружается в GitHub: для сборок веток и ручного запуска (`workflow_dispatch`, по умолчанию `debug_signing=true`) Gradle подписывает APK стандартной debug-подписью (`signingConfigs.debug` через `-PuseDebugSigning=true`) и проверяет его через `apksigner verify`. Для сборок по тегам `v*` (или при `debug_signing=false`) артефакт остаётся unsigned. При `workflow_dispatch` с `publish_release=true` или при пуше с маркером `[publish-apk]` в сообщении коммита workflow дополнительно публикует debug-подписанный APK в prerelease GitHub (`debug-vX.Y`) для прямой загрузки. Для постоянного пользовательского release-ключа запускайте `scripts/build-release.sh` на машине с JDK и Android SDK.
