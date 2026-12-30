# HMAC-java

Локальный HTTP-сервис для вычисления и проверки HMAC-SHA256. Требуются JDK 17+ и библиотеки из `lib/`.

## Подключение новой библиотеки

1. Ищем библиотеку в [Maven Central](https://central.sonatype.com/). Скачиваем JAR нужной версии и JAR-файлы ее зависимостей, если они требуются.
2. Кладем файлы в папку `lib/` в корне проекта.
3. В IntelliJ IDEA переходим в **File -> Project Structure -> Libraries -> lib -> +**, выбираем JAR-файлы и нажимаем **Apply**. В **Modules -> HMAC-java -> Dependencies** должна быть подключена библиотека `lib`.

## Подготовка к запуску

### OpenSSL на macOS и Linux

OpenSSL нужен при первом запуске для создания `config.json`. Проверяем его наличие в терминале.

```sh
openssl version
```

Если команда не найдена, устанавливаем OpenSSL для своей системы.

- **macOS.** Если Homebrew еще не установлен, то идем сюда - [инструкции на brew.sh](https://brew.sh/). После этого выполняем обе команды в терминале IntelliJ IDEA. 

  ```sh
  brew install openssl@3
  export PATH="$(brew --prefix openssl@3)/bin:$PATH"
  ```

- **Ubuntu / Debian.** Выполняем `sudo apt update && sudo apt install openssl`.

Теперь повторяем `openssl version`. 

### curl на macOS и Linux

Проверяем наличие curl командой `curl --version`. Если команда не найдена, устанавливаем curl для своей системы.

- **macOS.** Используем Homebrew. Выполняем обе команды в терминале IntelliJ IDEA.

  ```sh
  brew install curl
  export PATH="$(brew --prefix curl)/bin:$PATH"
  ```

- **Ubuntu / Debian.** Выполняем `sudo apt update && sudo apt install curl`.

После установки снова выполните `curl --version`.

### curl на Windows

Проверяем наличие curl командой `curl.exe --version`. Если команда не найдена, устанавливаем curl через WinGet.

```powershell
winget install --id cURL.cURL --exact
```

Если WinGet недоступен, скачиваем [официальный ZIP для Windows](https://curl.se/windows/), распаковываем его и добавляем папку `bin` с `curl.exe` в переменную пользователя `Path`.

После установки перезапускаем IntelliJ IDEA и снова выполняем `curl.exe --version` в Terminal.

## Запуск

Открываем терминал в idea и выполняем команды под свою ОС. Команды создают локальный `config.json`.

### macOS и Linux

```sh
if [ ! -e config.json ]; then
  (umask 077; set -C; sed "s|<base64>|$(openssl rand -base64 32)|" config.example.json > config.json)
fi
chmod 600 config.json
mkdir -p out
javac -encoding UTF-8 -cp 'lib/*' -d out src/ru/yandex/practicum/*.java
java -cp 'out:lib/*' ru.yandex.practicum.ServerHMAC
```

### Windows PowerShell

На винде нужно установить оболочку терминала в idea. В IntelliJ IDEA открываем **Settings -> Tools -> Terminal**. В поле **Shell path** пишем `powershell.exe`, жмем **OK** и открываем новую вкладку **Terminal**.

```powershell
if (-not (Test-Path config.json)) {
    $key = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($key) } finally { $rng.Dispose() }
    $secret = [Convert]::ToBase64String($key)
    (Get-Content config.example.json -Raw).Replace('<base64>', $secret) |
        Set-Content config.json -Encoding Ascii
}
New-Item -ItemType Directory -Force out | Out-Null
$sources = (Get-ChildItem src -Recurse -Filter *.java -File).FullName
javac -encoding UTF-8 -cp 'lib/*' -d out $sources
java -cp 'out;lib/*' ru.yandex.practicum.ServerHMAC
```

Команды создают `config.json` из шаблона `config.example.json`, если файла еще нет. Вручную заполнять настройки не нужно.

- `hmacAlg` — алгоритм HMAC, используется `SHA256`.
- `secret` — случайный ключ для создания и проверки подписей. Хранится в Base64.
- `listenPort` — порт сервера. По умолчанию сервер доступен по адресу `http://127.0.0.1:8080`.
- `maxMsgSizeBytes` — лимит размера каждого из полей `msg` и `signature`. По умолчанию 1 МиБ.

## API

После запуска сервера оставляем первую вкладку **Terminal** открытой, где запускали сервер. И открываем вторую вкладку, в которой будем выполнять запросы.

### macOS и Linux

Во втором запросе подставляем значение, полученное из первого запроса.
```sh
curl -sS http://127.0.0.1:8080/sign \
  -H 'Content-Type: application/json' \
  -d '{"msg":"hello"}'

curl -sS http://127.0.0.1:8080/verify \
  -H 'Content-Type: application/json' \
  -d '{"msg":"hello","signature":"<значение из ответа /sign>"}'
```

### Windows PowerShell

Во втором запросе подставляем значение, полученное из первого запроса.

```powershell
'{"msg":"hello"}' | curl.exe -sS -H 'Content-Type: application/json' --data-binary '@-' http://127.0.0.1:8080/sign

'{"msg":"hello","signature":"<значение из ответа /sign>"}' | curl.exe -sS -H 'Content-Type: application/json' --data-binary '@-' http://127.0.0.1:8080/verify
```

### Ожидаемые ответы

`POST /sign` возвращает HTTP 200 и подпись в Base64URL без паддинга. Значение зависит от сообщения и локального ключа.

```json
{"signature":"<подпись>"}
```

`POST /verify` возвращает HTTP 200. Для сообщения `hello` и подписи из предыдущего ответа ожидается результат:

```json
{"ok":true}
```

Если изменить сообщение и отправить ту же подпись, ответ будет таким:

```json
{"ok":false}
```

Некорректный JSON или поле отдают 400, превышение лимита отдает 413, неподдерживаемый тип содержимого отдает 415. Ответы об ошибке содержат поле `error` с кодом. Логи запросов видны в первой вкладке Terminal, где запущен сервер. В логах указан результат запроса, а ключ, подпись и текст сообщения скрыты.

## Смена ключа

HMAC подтверждает целостность и знание общего секрета. Сервис использует один активный ключ. Для смены ключа обновите `secret` в `config.json` и перезапустите сервер. После этого старые подписи перестанут проходить проверку.
