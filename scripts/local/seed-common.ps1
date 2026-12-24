Add-Type -AssemblyName System.Drawing

$container = if ($env:POSTGRES_CONTAINER) { $env:POSTGRES_CONTAINER } else { 'weezzy-postgres' }
$database = if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { 'weezzy' }
$dbUser = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { 'weezzy' }

function Invoke-Psql([string]$sql) {
    $previousEncoding = $global:OutputEncoding
    $global:OutputEncoding = New-Object System.Text.UTF8Encoding $false
    try {
        $result = $sql | docker exec -i $container psql -v ON_ERROR_STOP=1 -t -A -U $dbUser -d $database
    } finally {
        $global:OutputEncoding = $previousEncoding
    }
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
    return $items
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

function Connect-Bot([string]$email) {
    $registered = Invoke-Api 'POST' 'api/auth/register' @{ email = $email; password = $Password } $null
    if (Test-Failed $registered @(409)) { throw "Регистрация $email вернула $($registered.__status)" }
    Invoke-Psql "UPDATE users SET email_verified_at = now() WHERE email = '$email' AND email_verified_at IS NULL;" | Out-Null

    $login = Invoke-Api 'POST' 'api/auth/login' @{ email = $email; password = $Password } $null
    if (Test-Failed $login) { throw "Вход $email вернул $($login.__status). Пароль бота отличается?" }
    return $login.accessToken
}

function Add-MissingPhoto([string]$name, [string]$color, [string]$token) {
    $photos = @(Invoke-Api 'GET' 'api/profiles/me/photos' $null $token | Where-Object { $_ -and $_.id })
    if ($photos.Count -gt 0) { return }

    $bytes = New-PhotoBytes $name $color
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
