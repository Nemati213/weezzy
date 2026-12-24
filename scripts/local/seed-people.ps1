param(
    [int]$Count = 12,
    [string]$TargetEmail,
    [string]$ApiUrl = 'http://localhost:8081',
    [string]$Password = 'weezzy-bot-123'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'seed-common.ps1')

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

    $token = Connect-Bot $email

    if ($i -eq 1) {
        $skills = @(Get-Catalog 'api/skills' $token | ForEach-Object { $_.id })
        $interests = @(Get-Catalog 'api/interests' $token | ForEach-Object { $_.id })
        $goals = @(Get-Catalog 'api/goals' $token | ForEach-Object { $_.id })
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

    Add-MissingPhoto $name $colors[($i - 1) % $colors.Count] $token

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
