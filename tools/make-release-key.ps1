# 生成正式版的签名密钥，并帮你把它填到 GitHub 的 Secrets。密钥和密码只存在你选的文件夹和 GitHub 里。
# 已经有密钥时不会覆盖，只重新复制一次。
param(
    [string]$Folder = (Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'TailRemote 签名密钥'),
    [switch]$GenerateOnly
)
$ErrorActionPreference = 'Stop'
$keyFile = Join-Path $Folder 'release.p12'
$passwordFile = Join-Path $Folder '密码.txt'

if (Test-Path $keyFile) {
    if (-not (Test-Path $passwordFile)) { throw "找到了密钥，但缺少 $passwordFile" }
    Write-Host "使用已有的密钥：$keyFile"
} else {
    New-Item -ItemType Directory -Force $Folder | Out-Null
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($bytes)
    $password = -join ($bytes | ForEach-Object { $_.ToString('x2') })

    $rsa = New-Object Security.Cryptography.RSACng 4096
    $request = New-Object Security.Cryptography.X509Certificates.CertificateRequest(
        'CN=ThermalEX', $rsa,
        [Security.Cryptography.HashAlgorithmName]::SHA256,
        [Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $now = [DateTimeOffset]::UtcNow
    $certificate = $request.CreateSelfSigned($now.AddDays(-1), $now.AddYears(50))
    $pfx = $certificate.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $password)

    [IO.File]::WriteAllText($passwordFile, $password)
    [IO.File]::WriteAllBytes($keyFile, $pfx)
    Write-Host "已生成密钥：$keyFile"
}
Write-Host ''
Write-Host '请把整个文件夹再备份一份到 U 盘或密码管理器。丢了它，以后的版本就不能覆盖安装。' -ForegroundColor Yellow
if ($GenerateOnly) { return }

$page = 'https://github.com/ThermalEX/TailRemote-for-Android/settings/secrets/actions/new'
$secrets = @(
    @('RELEASE_KEYSTORE', [Convert]::ToBase64String([IO.File]::ReadAllBytes($keyFile))),
    @('RELEASE_KEYSTORE_PASSWORD', [IO.File]::ReadAllText($passwordFile))
)
foreach ($secret in $secrets) {
    Set-Clipboard $secret[1]
    Start-Process $page
    Write-Host ''
    Write-Host "在打开的网页里：Name 填 $($secret[0])，Secret 里按 Ctrl+V，然后点 Add secret。"
    Read-Host '完成后回到这里按回车'
}
Set-Clipboard ' '
Write-Host '两项都填好了，剪贴板已清空。如果开着 Windows 剪贴板历史（Win+V），请在那里也删掉。' -ForegroundColor Green
Read-Host '按回车关闭'
