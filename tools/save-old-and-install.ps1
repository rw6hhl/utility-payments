# Скрипт переноса данных старой версии «Коммуналки» и установки V0.18 через ADB.
# Запускать на компьютере с подключённым по USB телефоном (включена отладка по USB).

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$package = "com.rw6hhl.kommunalka"
$apkUrl = "https://raw.githubusercontent.com/rw6hhl/utility-payments/main/apk/V0.18.apk?t=" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$work = Join-Path $env:TEMP "kommunalka-fix"
New-Item -ItemType Directory -Force -Path $work | Out-Null
$apk = Join-Path $work "V0.18.apk"
$oldDb = Join-Path $work "kommunalka-old.db"

$adbCandidates = @(
    "C:\Users\TOSHIBA\AppData\Local\Android\Sdk\platform-tools\adb.exe",
    (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"),
    "adb"
)
$adb = $null
foreach ($candidate in $adbCandidates) {
    if ($candidate -eq "adb") {
        $cmd = Get-Command adb -ErrorAction SilentlyContinue
        if ($cmd) { $adb = $cmd.Source; break }
    } elseif (Test-Path $candidate) {
        $adb = $candidate; break
    }
}
if (-not $adb) {
    Write-Host "ADB не найден. Установите Android SDK Platform-Tools или запустите скрипт на компьютере, где есть adb." -ForegroundColor Red
    exit 1
}

Write-Host "Проверьте телефон: должен быть подключён по USB и включена «Отладка по USB»." -ForegroundColor Yellow
$connected = $false
for ($i = 0; $i -lt 30; $i++) {
    $lines = & $adb devices 2>$null
    if ($lines | Select-String -Pattern "\tdevice$") { $connected = $true; break }
    if ($i -eq 0) { Write-Host "Ожидаю подключения телефона... (подтвердите запрос на телефоне)" }
    Start-Sleep -Seconds 2
}
if (-not $connected) {
    Write-Host "Телефон не найден в adb. Включите «Для разработчиков» → «Отладка по USB», подключите кабель и запустите скрипт снова." -ForegroundColor Red
    exit 1
}

Write-Host "Скачиваю APK V0.18 с GitHub..."
Invoke-WebRequest -Uri $apkUrl -OutFile $apk -UseBasicParsing
if (-not (Test-Path $apk) -or (Get-Item $apk).Length -lt 10000) {
    Write-Host "Не удалось скачать APK." -ForegroundColor Red
    exit 1
}

Write-Host "Копирую APK в папку «Загрузки/Kommunalka» телефона..."
& $adb shell mkdir -p /sdcard/Download/Kommunalka | Out-Null
& $adb push $apk /sdcard/Download/Kommunalka/V0.18.apk | Out-Null
if ($LASTEXITCODE -ne 0) { Write-Host "Не удалось скопировать APK в телефон." -ForegroundColor Red; exit 1 }

Write-Host "Пробую установить V0.18 поверх старой версии (с сохранением данных)..."
$installOutput = & $adb install -r $apk 2>&1
if ($LASTEXITCODE -eq 0) {
    Write-Host "Готово: V0.18 установлена поверх старой версии, данные сохранены." -ForegroundColor Green
    & $adb shell am start -n "$package/.MainActivity" | Out-Null
    Write-Host "Файл APK также лежит в телефоне: Загрузки/Kommunalka/V0.18.apk"
    exit 0
}
Write-Host "Поверх не установилось (подпись старой версии отличается). Сохраняю старую базу данных..." -ForegroundColor Yellow

# Пытаемся вытащить базу данных старой версии (работает, если старая версия отладочная).
if (Test-Path $oldDb) { Remove-Item -Force $oldDb }
$redirect = "`"$adb`" exec-out run-as $package cat databases/kommunalka.db > `"$oldDb`""
cmd.exe /c $redirect | Out-Null
$dbOk = $false
if (Test-Path $oldDb) {
    $length = (Get-Item $oldDb).Length
    if ($length -gt 100) {
        $bytes = [System.IO.File]::ReadAllBytes($oldDb)
        $head = [System.Text.Encoding]::ASCII.GetString($bytes, 0, [Math]::Min(15, $bytes.Length))
        if ($head -eq "SQLite format 3") { $dbOk = $true }
    }
}

if ($dbOk) {
    Write-Host "Старая база сохранена ($((Get-Item $oldDb).Length) байт). Переношу в «Загрузки/Kommunalka/kommunalka-old.db»..."
    & $adb push $oldDb /sdcard/Download/Kommunalka/kommunalka-old.db | Out-Null
    Write-Host "Удаляю старую версию приложения..."
    & $adb uninstall $package | Out-Null
    Write-Host "Устанавливаю V0.18..."
    $out2 = & $adb install $apk 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Не удалось установить V0.18. Можно установить вручную: откройте на телефоне Загрузки/Kommunalka/V0.18.apk" -ForegroundColor Red
        Write-Host ($out2 | Out-String)
        exit 1
    }
    Write-Host "Запускаю приложение — старые настройки импортируются автоматически..." -ForegroundColor Green
    & $adb shell am start -n "$package/.MainActivity" | Out-Null
    Write-Host "Готово. Если пароли кабинетов не расшифровались (на Android 8+ из-за смены ключа подписи) — введите пароли заново в «Настройках»." -ForegroundColor Yellow
    exit 0
}

Write-Host "Не удалось автоматически сохранить базу данных старой версии (она не отладочная или закрыт доступ)." -ForegroundColor Red
Write-Host "Можно один раз удалить старую версию и установить V0.18 из файла Загрузки/Kommunalka/V0.18.apk, затем ввести настройки заново."
$answer = Read-Host "Всё равно удалить старую версию и установить V0.18? Введите ДА для продолжения"
if ($answer -ne "ДА" -and $answer -ne "Да" -and $answer -ne "да") {
    Write-Host "Отменено. Старая версия не тронута."
    exit 0
}
& $adb uninstall $package | Out-Null
& $adb install $apk | Out-Null
if ($LASTEXITCODE -eq 0) {
    & $adb shell am start -n "$package/.MainActivity" | Out-Null
    Write-Host "V0.18 установлена. Настройте приложение заново (или восстановите копию в «Настройках»)." -ForegroundColor Green
} else {
    Write-Host "Не удалось установить. Откройте на телефоне Загрузки/Kommunalka/V0.18.apk и установите вручную." -ForegroundColor Red
}






