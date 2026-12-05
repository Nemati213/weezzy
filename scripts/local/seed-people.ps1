param(
    [int]$Count = 12,
    [string]$TargetEmail,
    [string]$ApiUrl = 'http://localhost:8081',
    [string]$Password = 'weezzy-bot-123'
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$container = if ($env:POSTGRES_CONTAINER) { $env:POSTGRES_CONTAINER } else { 'weezzy-postgres' }
$database = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { 'weezzy' }
$dbUser = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { 'weezzy' }

$names = @(
    'Алина Смирнова', 'Иван Петров', 'Мария Козлова', 'Артём Волков', 'Дарья Соколова',
    'Никита Морозов', 'Полина Лебедева', 'Егор Новиков', 'Софья Павлова', 'Максим Фёдоров',
    'Вероника Орлова', 'Кирилл Зайцев', 'Ульяна Егорова', 'Тимур Абдуллаев', 'Ева Никитина',
    'Глеб Сорокин', 'Арина Белова', 'Лев Киселёв', 'Таисия Громова', 'Марк Захаров'
)
$faculties = @(
    @('ФИТиП', 'Программная инженерия'),
    @('ФПИиКТ', 'Компьютерные системы и технологии'),
    @('ФТМИ', 'Технологическое предпринимательство'),
    @('ФБИТ', 'Информационная безопасность'),
    @('ФЦТ', 'Дизайн цифровых продуктов')
)
$bios = @(
    'Люблю хакатоны и быстрые прототипы. Ищу людей в pet-проект.',
    'Пишу бэкенд, хочу собрать команду на студенческий стартап.',
    'Дизайнер интерфейсов, ищу разработчиков для совместного проекта.',
    'Увлекаюсь ML и олимпиадами, буду рад пообедать и пообщаться.',
    'Хочу найти единомышленников для участия в конкурсах и кейс-чемпионатах.'
)
$colors = @('#4F5BD5', '#00897B', '#C2185B', '#F57C00', '#5D4037', '#1976D2', '#7B1FA2', '#388E3C')

function Invoke-Psql([string]$sql) {
    $result = $sql | docker exec -i $container psql -v ON_ERROR_STOP=1 -t -A -U $dbUser -d $database
    if ($LASTEXITCODE -ne 0) { throw "psql exited with code $LASTEXITCODE" }
    return @($result | Where-Object { $_ -ne '' })
}

function Invoke-Api([string]$method, [string]$path, $body, [string]$token) {
    $headers = @{}
    if ($token) { $headers['Authorization'] = "Bearer $token" }
    $params = @{ Method = $method; Uri = "$ApiUrl/$path"; Headers = $headers; UseBasicParsing = $true }
    if ($null -ne $body) {
        $json = $body | ConvertTo-Json -Compress -Depth 5
        $params['Body'] = [Text.Encoding]::UTF8.GetBytes($json)
        $params['ContentType'] = 'application/json; charset=utf-8'
    }
    try {
        $response = Invoke-WebRequest @params
        $text = [Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
        if ($text) { return $text | ConvertFrom-Json }
        return $null
    } catch [System.Net.WebException] {
        $status = [int]$_.Exception.Response.StatusCode
        if ($status -eq 0) { throw "Backend $ApiUrl недоступен: $($_.Exception.Message)" }
        return [pscustomobject]@{ __status = $status }
    }
}

function Test-Failed($response, [int[]]$allowed = @()) {
    return $null -ne $response -and $response.PSObject.Properties['__status'] -and
        $allowed -notcontains $response.__status
}

function Get-Catalog([string]$path, [string]$token) {
    $items = @()
    $page = 0
    do {
        $response = Invoke-Api 'GET' "$path`?page=$page&size=100" $null $token
        if (Test-Failed $response) { throw "GET $path вернул $($response.__status)" }
        $items += $response.content
        $page++
    } while ($response.hasNext)
    return @($items | ForEach-Object { $_.id })
}

function New-PhotoBytes([string]$name, [string]$color) {
    $bitmap = New-Object System.Drawing.Bitmap 600, 750
    $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
    $graphics.Clear([System.Drawing.ColorTranslator]::FromHtml($color))
    $graphics.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAlias
    $font = New-Object System.Drawing.Font 'Segoe UI', 160, ([System.Drawing.FontStyle]::Bold)
    $format = New-Object System.Drawing.StringFormat
    $format.Alignment = [System.Drawing.StringAlignment]::Center
    $format.LineAlignment = [System.Drawing.StringAlignment]::Center
    $initials = ($name -split ' ' | ForEach-Object { $_.Substring(0, 1) }) -join ''
    $graphics.DrawString($initials, $font, [System.Drawing.Brushes]::White,
        (New-Object System.Drawing.RectangleF 0, 0, 600, 750), $format)
    $stream = New-Object System.IO.MemoryStream
    $bitmap.Save($stream, [System.Drawing.Imaging.ImageFormat]::Jpeg)
    $graphics.Dispose(); $bitmap.Dispose(); $font.Dispose()
    return $stream.ToArray()
}

function Pick([object[]]$items, [int]$count) {
    if (-not $items -or $items.Count -eq 0) { return @() }
    return @($items | Get-Random -Count ([Math]::Min($count, $items.Count)))
}

$targetProfileId = $null
$targetSignals = @{ skills = @(); interests = @(); goals = @() }
if ($TargetEmail) {
    $email = $TargetEmail.Replace("'", "''")
    $targetProfileId = Invoke-Psql "SELECT p.id FROM profiles p JOIN users u ON u.id = p.user_id WHERE lower(u.email) = lower('$email');" |
        Select-Object -First 1
    if (-not $targetProfileId) { throw "Профиль для $TargetEmail не найден" }
    $targetSignals.skills = Invoke-Psql "SELECT skill_id FROM profile_skills WHERE profile_id = '$targetProfileId';"
    $targetSignals.interests = Invoke-Psql "SELECT interest_id FROM profile_interests WHERE profile_id = '$targetProfileId';"
    $targetSignals.goals = Invoke-Psql "SELECT goal_id FROM profile_goals WHERE profile_id = '$targetProfileId';"
}

$likers = [Math]::Ceiling($Count / 2)
for ($i = 1; $i -le $Count; $i++) {
    $email = 'bot{0:D2}@weezzy.test' -f $i
    $name = $names[($i - 1) % $names.Count]
    $faculty = $faculties[($i - 1) % $faculties.Count]

    $registered = Invoke-Api 'POST' 'api/auth/register' @{ email = $email; password = $Password } $null
    if (Test-Failed $registered @(409)) { throw "Регистрация $email вернула $($registered.__status)" }
    Invoke-Psql "UPDATE users SET email_verified_at = now() WHERE email = '$email' AND email_verified_at IS NULL;" | Out-Null

    $login = Invoke-Api 'POST' 'api/auth/login' @{ email = $email; password = $Password } $null
    if (Test-Failed $login) { throw "Вход $email вернул $($login.__status). Пароль бота отличается?" }
    $token = $login.accessToken

    if ($i -eq 1) {
        $skills = Get-Catalog 'api/skills' $token
        $interests = Get-Catalog 'api/interests' $token
        $goals = Get-Catalog 'api/goals' $token
        if ($skills.Count -eq 0 -or $interests.Count -eq 0 -or $goals.Count -eq 0) {
            throw 'Каталоги пустые: сначала запусти scripts\local\seed-catalogs.ps1'
        }
    }

    $profile = Invoke-Api 'GET' 'api/profiles/me' $null $token
    if (Test-Failed $profile @(404)) { throw "GET профиля $email вернул $($profile.__status)" }
    if ($profile.PSObject.Properties['__status']) {
        $profile = Invoke-Api 'POST' 'api/profiles' @{
            displayName = $name
            bio = $bios[($i - 1) % $bios.Count]
            telegram = 'weezzy_bot{0:D2}' -f $i
            faculty = $faculty[0]
            studyProgram = $faculty[1]
            course = (($i - 1) % 4) + 1
        } $token
        if (Test-Failed $profile) { throw "Создание профиля $email вернуло $($profile.__status)" }
    }

    $signalPlan = @(
        @{ path = 'skills'; ids = @(Pick $targetSignals.skills 2) + @(Pick $skills 3) },
        @{ path = 'interests'; ids = @(Pick $targetSignals.interests 2) + @(Pick $interests 3) },
        @{ path = 'goals'; ids = @(Pick $targetSignals.goals 1) + @(Pick $goals 1) }
    )
    foreach ($plan in $signalPlan) {
        foreach ($id in ($plan.ids | Select-Object -Unique)) {
            $added = Invoke-Api 'POST' "api/profiles/me/$($plan.path)/$id" $null $token
            if (Test-Failed $added @(409)) { throw "Добавление $($plan.path) вернуло $($added.__status)" }
        }
    }

    $photos = @(Invoke-Api 'GET' 'api/profiles/me/photos' $null $token | Where-Object { $_ -and $_.id })
    if ($photos.Count -eq 0) {
        $bytes = New-PhotoBytes $name $colors[($i - 1) % $colors.Count]
        $upload = Invoke-Api 'POST' 'api/profiles/me/photos/uploads' @{
            contentType = 'image/jpeg'
            sizeBytes = $bytes.Length
        } $token
        if (Test-Failed $upload) { throw "Создание загрузки фото вернуло $($upload.__status)" }
        $photoFile = [System.IO.Path]::GetTempFileName()
        try {
            [System.IO.File]::WriteAllBytes($photoFile, $bytes)
            $code = & curl.exe -sS -o NUL -w '%{http_code}' -X PUT -H 'Content-Type: image/jpeg' `
                --data-binary "@$photoFile" $upload.uploadUrl
            if ($code -ne '200') { throw "Загрузка фото в хранилище вернула $code" }
        } finally {
            Remove-Item $photoFile -ErrorAction SilentlyContinue
        }
        $confirmed = Invoke-Api 'POST' "api/profiles/me/photos/$($upload.photoId)/confirm" $null $token
        if (Test-Failed $confirmed) { throw "Подтверждение фото вернуло $($confirmed.__status)" }
    }

    $activated = Invoke-Api 'PATCH' 'api/profiles/me' @{ status = 'ACTIVE' } $token
    if (Test-Failed $activated) { throw "Активация $email вернула $($activated.__status)" }

    $liked = ''
    if ($targetProfileId -and $i -le $likers) {
        $vote = Invoke-Api 'POST' "api/votes/$targetProfileId" @{ action = 'LIKE' } $token
        if (Test-Failed $vote) { throw "Лайк от $email вернул $($vote.__status)" }
        $liked = ', лайкнул цель'
    }
    Write-Host "$email — $name готов$liked"
}

Write-Host "Готово: $Count тестовых людей, пароль '$Password'."
