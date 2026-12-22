# PyPocket — запуск Python на Android

Нативный Android-проект на Java с редактором Python-кода, кнопкой запуска и областью вывода. Встроен CPython через Chaquopy, настроена библиотека `requests`. На старте редактор содержит пример отправки формы на `ctxt.io`; сетевые запросы запускаются на рабочем потоке, чтобы не блокировать интерфейс.

## Сборка APK

Требуются JDK 17, Android SDK (API 36) и доступ Gradle к Google Maven/Maven Central.

```bash
cd android
./gradlew :app:assembleDebug
```

Результат: `android/app/build/outputs/apk/debug/app-debug.apk`.

APK собирается через GitHub Actions workflow `.github/workflows/pypocket-android.yml` при push изменений Android-кода либо вручную через **Actions → PyPocket Android APK → Run workflow**. После успешного завершения откройте запуск workflow и скачайте artifact **PyPocket-debug-APK** — внутри `app-debug.apk`. Это installable debug APK, подписанный Android debug-ключом. В этой среде APK не собран, поэтому до запуска workflow готовой ссылки на файл нет. Не устанавливайте старые APK из `handoff/` — они относятся к прежнему приложению TSUYU, а не к PyPocket.

## Python и система

Это приложение для Android, а не Linux/Windows-окружение. Код исполняет встроенный CPython Android ABI через Chaquopy; версия выбрана как Python 3.12 (`python { version '3.12' }`), а не системный Python на этом агенте. Chaquopy поставляет совместимую версию своей линейки 3.12; точный patch-релиз зависит от выбранного выпуска плагина/репозитория и не гарантируется как именно 3.12.12. `requests` поставляется в APK и работает при наличии интернет-соединения.

Приложение предназначено для ручного запуска доверенного кода. Скрипты получают разрешения процесса приложения (в частности сеть), поэтому запускайте только код, которому доверяете. Вывод консоли собирается в памяти.
