param(
    [string]$TargetEmail,
    [string]$ApiUrl = 'http://localhost:8081',
    [string]$Password = 'weezzy-bot-123'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'seed-common.ps1')

$people = [ordered]@{
    'Саша' = @{ email = 'bot49@weezzy.test'; faculty = 'ИВТ'; course = 3; color = '#4F5BD5'
        bio = 'Снимаю на мыльницу. Ищу ребят на хакатон' }
    'Лёша' = @{ email = 'bot50@weezzy.test'; faculty = 'КТ'; course = 2; color = '#00897B'
        bio = 'Делаю синтезатор из старой клавиатуры. Кто хочет поиграть вместе?' }
    'Азиз' = @{ email = 'bot51@weezzy.test'; faculty = 'ИС'; course = 4; color = '#C2185B'
        bio = 'Хочу собрать карту мест, где можно спокойно поработать между парами.' }
    'Александра' = @{ email = 'bot52@weezzy.test'; faculty = 'Мультимедиа'; course = 2; color = '#F57C00'
        bio = 'Вечерами монтирую короткий метр про общагу. Нужна помощь со звуком.' }
    'Дима' = @{ email = 'team01@weezzy.test' }
    'Катя' = @{ email = 'team02@weezzy.test' }
    'Константин-Александр' = @{ email = 'team03@weezzy.test' }
    'Вика' = @{ email = 'team04@weezzy.test' }
    'Тимур' = @{ email = 'team05@weezzy.test' }
    'Соня' = @{ email = 'team06@weezzy.test' }
    'Ян' = @{ email = 'team07@weezzy.test' }
}

$teams = @(
    @{
        name = 'Орбита'
        purpose = 'Делаем карту событий ИТМО. Хотим, чтобы на ней были и лекции, и квартирники.'
        about = 'Собираемся по средам на Кронверкском. Первую версию хотим показать к весне.'
        owner = 'Азиз'
        members = [ordered]@{ 'Лёша' = 'Бэкенд'; 'Александра' = 'Контент'; 'Азиз' = 'Карты и данные' }
        positions = @(
            @{ name = 'Android-разработчик'; seats = 1; days = 6
                text = 'Нужен экран карты с фильтрами по корпусам и датам.'
                common = @('Kotlin', 'Compose'); other = @('Google Maps SDK')
                title = 'Собираем мобильную часть'
                ad = 'Бэкенд уже отдаёт события, не хватает приложения.' },
            @{ name = 'Дизайнер'; seats = 2; days = 12
                text = 'Придумать, как собрать лекции, выставки и квартирники на одной карте.'
                other = @('Figma'); title = 'Ищем дизайнера' }
        )
    },
    @{
        name = 'Общага, дубль два'
        purpose = 'Снять короткий метр про общагу и успеть подать его на студенческий фестиваль.'
        owner = 'Александра'
        members = [ordered]@{ 'Александра' = 'Режиссёр' }
        positions = @(
            @{ name = 'Звукорежиссёр'; seats = 1; days = 1
                text = 'Записать звук на площадке и свести три сцены.'
                other = @('Запись звука', 'Ableton Live', 'Сведение'); title = 'Нужен звук' }
        )
    },
    @{
        name = 'Третий не лишний'
        purpose = 'Едем на хакатон в эти выходные, задачу выбираем на месте.'
        owner = 'Дима'
        members = [ordered]@{ 'Дима' = 'Бэкенд'; 'Катя' = 'Аналитик' }
        positions = @(
            @{ name = 'Третий участник'; seats = 1; days = 0
                text = 'Нужен человек, который соберёт презентацию и выступит с ней на защите.'
                title = 'Ищем третьего' }
        )
    },
    @{
        name = 'Межфакультетская лаборатория киберфизических систем: ' +
            'сборная на всероссийскую олимпиаду по робототехнике'
        purpose = 'Готовим сборную к финалу олимпиады: проектируем манипулятор, который сортирует ' +
            'детали на конвейере, пишем для него систему управления и компьютерное зрение, собираем ' +
            "стенд и защищаем проект перед жюри.`nПосле финала хотим оставить стенд в университете, " +
            'чтобы на нём учились следующие команды.'
        about = 'Встречаемся два раза в неделю в лаборатории на Биржевой. Детали, датчики и доступ ' +
            "к станкам есть.`nОпыт в робототехнике не обязателен, первые две недели разбираемся вместе."
        owner = 'Константин-Александр'
        members = [ordered]@{
            'Саша' = 'Инженер-конструктор'
            'Константин-Александр' = 'Руководитель направления компьютерного зрения'
            'Азиз' = 'Программист контроллеров'
            'Лёша' = 'Электронщик'
            'Вика' = 'Аналитик'
            'Тимур' = 'Инженер-конструктор'
            'Соня' = 'Менеджер проекта'
        }
        positions = @(
            @{ name = 'Разработчик системы управления манипулятором и интеграции с конвейером'
                seats = 3; days = 40
                text = 'Связать контроллер манипулятора с камерой и конвейером, настроить обмен ' +
                    'сообщениями и аварийную остановку.'
                common = @('Kotlin', 'Java', 'Электроника')
                other = @('ROS 2', 'C++', 'Программирование микроконтроллеров STM32', 'Docker',
                    'Linux', 'Git', 'CAN')
                title = 'Расширяем сборную перед финалом'
                ad = 'Нужны люди, готовые заниматься проектом до конца февраля.' },
            @{ name = 'Инженер по компьютерному зрению'; seats = 2; days = 40
                text = 'Распознавать тип и положение детали.'
                common = @('Java'); other = @('Python', 'OpenCV', 'PyTorch')
                title = 'Расширяем сборную перед финалом' },
            @{ name = 'Технический писатель'; seats = 1; days = 14; other = @('LaTeX')
                title = 'Готовим документацию' },
            @{ name = 'Дизайнер презентации'; seats = 1; days = 21; other = @('Figma')
                title = 'Готовим защиту' },
            @{ name = 'Помощник на стенде'; seats = 5; days = 3; title = 'Собираем стенд' }
        )
    },
    @{
        name = 'Го'
        purpose = 'Турнир по го.'
        owner = 'Ян'
        members = [ordered]@{ 'Ян' = 'Капитан' }
        positions = @(
            @{ name = 'Игрок'; seats = 2; days = 9; title = 'Набор' }
        )
    }
)

function Send-Api([string]$method, [string]$path, $body, [string]$token) {
    $response = Invoke-Api $method $path $body $token
    if (Test-Failed $response) { throw "$method $path вернул $($response.__status)" }
    return $response
}

function Connect-Person([string]$name, $person) {
    $token = Connect-Bot $person.email
    $profile = Invoke-Api 'GET' 'api/profiles/me' $null $token
    if (Test-Failed $profile @(404)) { throw "GET профиля $($person.email) вернул $($profile.__status)" }
    if ($profile.PSObject.Properties['__status']) {
        $profile = Send-Api 'POST' 'api/profiles' @{
            displayName = $name
            bio = $person.bio
            faculty = $person.faculty
            course = $person.course
        } $token
    } elseif ($profile.displayName -ne $name) {
        Write-Warning "$($person.email) уже существует как $($profile.displayName), в прототипе это $name"
    }
    if ($person.color) { Add-MissingPhoto $name $person.color $token }
    return @{ token = $token; profileId = $profile.id }
}

function Select-SkillIds($position) {
    $wanted = @($position.common | Where-Object { $_ })
    $rest = @($position.other | Where-Object { $_ })
    $total = $wanted.Count + $rest.Count
    $common = @(@($wanted | Where-Object { $targetSkills -contains $_ }) + $targetSkills |
        Select-Object -Unique | Select-Object -First $wanted.Count)
    $other = @($rest + $catalogNames | Where-Object { $targetSkills -notcontains $_ } |
        Select-Object -Unique | Select-Object -First ($total - $common.Count))
    return @($common + $other | ForEach-Object { $catalog[$_] })
}

function Set-Position($token, $teamId, $existing, $body) {
    if ($existing) {
        return Send-Api 'PUT' "api/teams/$teamId/positions/$($existing.id)" $body $token
    }
    return Send-Api 'POST' "api/teams/$teamId/positions" $body $token
}

function Join-Team($token, $teamId, $member, $positionId) {
    $pending = (Send-Api 'GET' 'api/team-invitations/me?size=100' $null $member.token).content |
        Where-Object { $_.teamId -eq $teamId } | Select-Object -First 1
    if (-not $pending) {
        $pending = Send-Api 'POST' "api/teams/$teamId/invitations" @{
            inviteeProfileId = $member.profileId
            positionId = $positionId
        } $token
    }
    Send-Api 'POST' "api/team-invitations/$($pending.id)/accept" $null $member.token | Out-Null
}

$targetProfileId = $null
if ($TargetEmail) {
    if (@($people.Values | ForEach-Object { $_.email }) -contains $TargetEmail) {
        throw "$TargetEmail состоит в тестовых командах: свои команды в ленте не показываются"
    }
    $email = $TargetEmail.Replace("'", "''")
    $targetProfileId = Invoke-Psql "SELECT p.id FROM profiles p JOIN users u ON u.id = p.user_id WHERE lower(u.email) = lower('$email');" |
        Select-Object -First 1
    if (-not $targetProfileId) { throw "Профиль для $TargetEmail не найден" }
}

$skillNames = @($teams | ForEach-Object { $_.positions } | ForEach-Object { @($_.common) + @($_.other) } |
    Where-Object { $_ } | Select-Object -Unique)
$skillRows = ($skillNames | ForEach-Object { "('$($_.Replace("'", "''"))')" }) -join ', '
Invoke-Psql @"
INSERT INTO skills (id, name, created_at)
SELECT gen_random_uuid(), sample.name, now() FROM (VALUES $skillRows) AS sample(name)
ON CONFLICT (lower(name)) DO NOTHING;
"@ | Out-Null

$accounts = @{}
foreach ($name in $people.Keys) { $accounts[$name] = Connect-Person $name $people[$name] }
$profileIds = ($accounts.Values | ForEach-Object { "'$($_.profileId)'" }) -join ', '
Invoke-Psql "UPDATE profiles SET status = 'ACTIVE' WHERE id IN ($profileIds) AND status <> 'ACTIVE';" | Out-Null

$catalog = @{}
$skillById = @{}
Get-Catalog 'api/skills' $accounts['Саша'].token | ForEach-Object {
    $catalog[$_.name] = $_.id
    $skillById[$_.id] = $_.name
}
$catalogNames = @($catalog.Keys | Sort-Object)
if ($targetProfileId) {
    $targetSkills = @(Invoke-Psql "SELECT skill_id FROM profile_skills WHERE profile_id = '$targetProfileId';" |
        ForEach-Object { $skillById[$_] } | Sort-Object)
    if ($targetSkills.Count -eq 0) { Write-Warning "У $TargetEmail нет навыков, совпадений не будет" }
} else {
    $targetSkills = @($teams | ForEach-Object { $_.positions } | ForEach-Object { $_.common } |
        Where-Object { $_ } | Select-Object -Unique)
}

foreach ($plan in $teams) {
    $token = $accounts[$plan.owner].token
    $body = @{ name = $plan.name; purpose = $plan.purpose; description = $plan.about }
    $own = (Send-Api 'GET' 'api/teams/me?status=ACTIVE&size=100' $null $token).content |
        Where-Object { $_.owner -and $_.name -eq $plan.name } | Select-Object -First 1
    if ($own) {
        $team = Send-Api 'PUT' "api/teams/$($own.teamId)" $body $token
    } else {
        $team = Send-Api 'POST' 'api/teams' ($body + @{
            ownerPositionName = $plan.members[$plan.owner]
        }) $token
    }
    $positions = @{}
    foreach ($position in $team.positions) { $positions[$position.name] = $position }
    $joined = @($team.members | ForEach-Object { $_.profileId })

    foreach ($name in $plan.members.Keys) {
        if ($joined -contains $accounts[$name].profileId) { continue }
        $role = $plan.members[$name]
        if (-not $positions[$role]) {
            $positions[$role] = Set-Position $token $team.id $null @{
                name = $role
                capacity = @($plan.members.Values | Where-Object { $_ -eq $role }).Count
                skillIds = @()
            }
        }
        Join-Team $token $team.id $accounts[$name] $positions[$role].id
    }

    $requests = (Send-Api 'GET' "api/teams/$($team.id)/requests/me?status=OPEN&size=100" $null $token).content
    foreach ($open in $plan.positions) {
        $existing = $positions[$open.name]
        $position = Set-Position $token $team.id $existing @{
            name = $open.name
            description = $open.text
            capacity = $open.seats + [int]$existing.filledSlotsCount
            skillIds = [string[]]@(Select-SkillIds $open)
        }
        $ad = @{
            title = $open.title
            description = $open.ad
            recruitmentDeadline = (Get-Date).Date.AddDays($open.days).ToString('yyyy-MM-dd') + 'T23:59:00'
        }
        $request = $requests | Where-Object { $_.positions.teamPositionId -contains $position.id } |
            Select-Object -First 1
        if ($request) {
            Send-Api 'PUT' "api/team-requests/$($request.id)" $ad $token | Out-Null
        } else {
            Send-Api 'POST' "api/teams/$($team.id)/requests" ($ad + @{ positionIds = @($position.id) }) $token |
                Out-Null
        }
    }
    $state = if ($own) { 'обновлена' } else { 'создана' }
    Write-Host "$($plan.name) — ${state}: участников $($plan.members.Count), позиций $($plan.positions.Count)"
}

Write-Host "Готово: $($teams.Count) команд, пароль участников '$Password'."
