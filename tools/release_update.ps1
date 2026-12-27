#Requires -Version 7.0
<#
.SYNOPSIS
  生成并校验 UPC Pocket 新版（com.upcpocket.next）应用内更新清单、独立签名和校验文件。

.DESCRIPTION
  只做本地生成与自检，不上传 GitHub Release。自动拒绝 debug / testOnly APK。
  当传入 -Latest 时，同时按 docs/updates/README.md 与 ADR 004 原字节核对并携带旧版
  update.json / update.sig（com.upcpocket.app），使 6 件套附件一次校齐。
  支持 -VerifyPreparedDirectory 对已生成目录执行离线复检。

  私钥路径只从环境变量 UPCPOCKET_UPDATE_PRIVATE_KEY 读取，脚本不打印、不复制私钥。
  公钥文件 docs/updates/upcpocket-update-public-key.b64 与应用内 BuildConfig 同源。

.EXAMPLE
  $env:UPCPOCKET_UPDATE_PRIVATE_KEY = '<仓库外私钥路径>'
  .\tools\release_update.ps1 `
    -Apk '<构建目录>\UPC-Pocket-2.0.4.apk' `
    -VersionName '2.0.4' -VersionCode 25 `
    -NotesPath '<更新说明路径>' `
    -OutputDirectory '<空输出目录>' `
    -Latest -LegacyUpdateJson '<旧线目录>\update.json' -LegacyUpdateSig '<旧线目录>\update.sig'
#>
[CmdletBinding(DefaultParameterSetName = 'Prepare')]
param(
    [Parameter(Mandatory, ParameterSetName = 'Prepare')] [string] $Apk,
    [Parameter(Mandatory, ParameterSetName = 'Prepare')] [string] $VersionName,
    [Parameter(Mandatory, ParameterSetName = 'Prepare')] [int] $VersionCode,
    [Parameter(Mandatory, ParameterSetName = 'Prepare')] [string] $NotesPath,
    [Parameter(Mandatory, ParameterSetName = 'Prepare')] [string] $OutputDirectory,
    [Parameter(ParameterSetName = 'Prepare')] [string] $Tag = "v$VersionName",
    [Parameter(ParameterSetName = 'Prepare')] [string] $PublishedAt,
    [Parameter(Mandatory, ParameterSetName = 'VerifyPrepared')] [string] $VerifyPreparedDirectory,
    [Parameter(ParameterSetName = 'Library')] [switch] $LoadFunctionsOnly,
    [string] $ExpectedSignerSha256 = 'c8e461698efe19ee6ad5fb635dd28eaf860596caea2b2756efa5ce6b2051a23c',
    # 仅供本机 debug 受控 E2E 使用；正式发布保持默认生产公钥。
    [string] $ExpectedPublicKeyFile = '',
    [string] $ExpectedPqPublicKeyFile = '',
    [switch] $Latest,
    [string] $LegacyUpdateJson = '',
    [string] $LegacyUpdateSig = '',
    [string] $LegacyPublicKeyFile = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$script:RepoRoot = Split-Path -Parent $PSScriptRoot
$script:NewPackageName = 'com.upcpocket.next'
$script:LegacyPackageName = 'com.upcpocket.app'
# Original assets published at https://github.com/dlam12138/UPCPocket/releases/tag/v2.0.3.
$script:FrozenLegacyChecksums = [ordered]@{
    'update.json' = '091867fc56cc134c7e5dd9de2b6ca231ad66e65bd8a55b004e7aee7d4a2d9a89'
    'update.sig' = '56f3aa94a9030f12eab2de81a20dd0638037ba27ece79d75db64a77fb9c6afb1'
}
$script:MaxApkBytes = 50L * 1024L * 1024L
$script:MinApkBytes = 256L * 1024L
$script:MaxManifestBytes = 64 * 1024
$script:MaxSigBytes = 1024
$script:MlDsa65SigBytes = 3309
$script:PqRequiredMinVersionCode = 101
$script:DefaultPublicKeyFile = Join-Path $script:RepoRoot 'docs\updates\upcpocket-update-public-key.b64'
$script:DefaultPqPublicKeyFile = Join-Path $script:RepoRoot 'docs\updates\upcpocket-update-pq-public-key.b64'
$script:PqSignerDir = Join-Path $script:RepoRoot 'tools\pqc-update-sign'

function Resolve-GoExe {
    $cmd = Get-Command go -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $localGo = Join-Path $env:USERPROFILE '.local\go\bin\go.exe'
    if (Test-Path -LiteralPath $localGo -PathType Leaf) { return $localGo }
    Fail '找不到 Go 工具链（ML-DSA-65 混合签名需要 Go 1.27+）'
}

function Assert-PqSignedManifestFile(
    [string] $manifestPath,
    [string] $pqSigPath,
    [string] $pqPublicKeyFile
) {
    if (-not (Test-Path -LiteralPath $pqSigPath -PathType Leaf)) { Fail "缺少抗量子签名文件：$pqSigPath" }
    if (-not (Test-Path -LiteralPath $pqPublicKeyFile -PathType Leaf)) { Fail "缺少抗量子公钥文件：$pqPublicKeyFile" }
    $sigInfo = Get-Item -LiteralPath $pqSigPath
    if ($sigInfo.Length -ne $script:MlDsa65SigBytes) {
        Fail "ML-DSA-65 签名长度异常：$($sigInfo.Length)（期望 $($script:MlDsa65SigBytes)）"
    }
    $goExe = Resolve-GoExe
    Push-Location $script:PqSignerDir
    try {
        & $goExe run . verify --public $pqPublicKeyFile --input $manifestPath --signature $pqSigPath | Out-Null
        if ($LASTEXITCODE -ne 0) {
            Fail "清单原始 UTF-8 字节 ML-DSA-65 验签失败：$manifestPath"
        }
    } finally {
        Pop-Location
    }
}

function Fail([string] $message) {
    throw "release_update: $message"
}

function Get-SdkRoot {
    foreach ($candidate in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)) {
        if ($candidate -and (Test-Path -LiteralPath $candidate)) { return $candidate }
    }
    $localProperties = Join-Path $script:RepoRoot 'local.properties'
    if (Test-Path -LiteralPath $localProperties) {
        $line = Get-Content -LiteralPath $localProperties |
            Where-Object { $_ -match '^sdk\.dir=' } |
            Select-Object -First 1
        if ($line) {
            return ($line -replace '^sdk\.dir=', '').Replace('\:', ':').Replace('\\', '\')
        }
    }
    Fail '找不到 Android SDK；请设置 ANDROID_HOME 或在 local.properties 写 sdk.dir。'
}

function Get-BuildTool([string] $sdkRoot, [string] $name) {
    $buildTools = Join-Path $sdkRoot 'build-tools'
    $version = Get-ChildItem -LiteralPath $buildTools -Directory |
        Sort-Object { [version]($_.Name -replace '[^0-9.].*$', '') } -Descending |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName $name) } |
        Select-Object -First 1
    if (-not $version) { Fail "找不到 build-tools/$name" }
    return (Join-Path $version.FullName $name)
}

function Get-Field([string[]] $lines, [string] $pattern) {
    $line = $lines | Where-Object { $_ -match $pattern } | Select-Object -First 1
    if (-not $line) { return $null }
    return $line
}

function Assert-ApkNotDebugOrTest([string[]] $badgingLines, [string[]] $manifestXmlTreeLines) {
    if ($badgingLines | Where-Object { $_ -match '^\s*application-debuggable\b' }) {
        Fail '拒绝 debuggable APK（仅允许 release 构建）'
    }
    if ($badgingLines | Where-Object { $_ -match '^\s*testOnly\b' }) {
        Fail '拒绝 testOnly APK'
    }
    if ($manifestXmlTreeLines) {
        if ($manifestXmlTreeLines | Where-Object { $_ -match 'android:debuggable\([^)]*\)=\([^)]*\)(?:0xffffffff|0x1\b|true\b)' }) {
            Fail '拒绝 Manifest 标记 android:debuggable=true 的 APK'
        }
        if ($manifestXmlTreeLines | Where-Object { $_ -match 'android:testOnly\([^)]*\)=\([^)]*\)(?:0xffffffff|0x1\b|true\b)' }) {
            Fail '拒绝 Manifest 标记 android:testOnly=true 的 APK'
        }
        if ($manifestXmlTreeLines | Where-Object { $_ -match '^\s*E:\s*instrumentation\b' }) {
            Fail '拒绝含 <instrumentation> 的测试 APK'
        }
    }
}

function Test-ApkArtifact(
    [string] $apkPath,
    [string] $expectedPackage,
    [string] $expectedVersionName,
    [int] $expectedVersionCode,
    [string] $expectedSignerSha256
) {
    if (-not (Test-Path -LiteralPath $apkPath -PathType Leaf)) { Fail "APK 不存在：$apkPath" }
    $apkFileName = [IO.Path]::GetFileName($apkPath)
    if ($apkFileName -ne "UPC-Pocket-$expectedVersionName.apk") {
        Fail "APK 文件名必须为 UPC-Pocket-$expectedVersionName.apk（实际：$apkFileName）"
    }

    $sdkRoot = Get-SdkRoot
    $aapt2 = Get-BuildTool $sdkRoot 'aapt2.exe'
    $apksigner = Get-BuildTool $sdkRoot 'apksigner.bat'

    $badging = & $aapt2 dump badging $apkPath
    if ($LASTEXITCODE -ne 0) { Fail 'aapt2 dump badging 读取 APK 失败' }
    $manifestTree = & $aapt2 dump xmltree $apkPath --file AndroidManifest.xml
    if ($LASTEXITCODE -ne 0) { Fail 'aapt2 dump xmltree 读取 AndroidManifest.xml 失败' }

    Assert-ApkNotDebugOrTest -badgingLines $badging -manifestXmlTreeLines $manifestTree

    $packageLine = Get-Field $badging '^package:'
    if (-not $packageLine) { Fail 'APK 缺少 package 信息' }
    if ($packageLine -notmatch "name='([^']+)'") { Fail '无法解析包名' }
    $apkPackage = $Matches[1]
    if ($apkPackage -ne $expectedPackage) { Fail "包名不匹配：$apkPackage（期望 $expectedPackage）" }
    if ($packageLine -notmatch "versionCode='([0-9]+)'") { Fail '无法解析 versionCode' }
    $apkCode = [int]$Matches[1]
    if ($apkCode -ne $expectedVersionCode) { Fail "APK versionCode=$apkCode，与期望 $expectedVersionCode 不一致" }
    if ($packageLine -notmatch "versionName='([^']+)'") { Fail '无法解析 versionName' }
    $apkName = $Matches[1]
    if ($apkName -ne $expectedVersionName) { Fail "APK versionName=$apkName，与期望 $expectedVersionName 不一致" }
    $minSdkLine = Get-Field $badging '^minSdkVersion:'
    if (-not $minSdkLine -or $minSdkLine -notmatch "minSdkVersion:'([0-9]+)'") {
        Fail '无法解析 minSdkVersion'
    }
    $minSdk = [int]$Matches[1]

    $apkInfo = Get-Item -LiteralPath $apkPath
    $sizeBytes = [long]$apkInfo.Length
    if ($sizeBytes -lt $script:MinApkBytes -or $sizeBytes -gt $script:MaxApkBytes) {
        Fail "APK 大小超出边界：$sizeBytes"
    }
    $sha256 = (Get-FileHash -LiteralPath $apkPath -Algorithm SHA256).Hash.ToLowerInvariant()

    $certOutput = & $apksigner verify --print-certs $apkPath 2>&1
    if ($LASTEXITCODE -ne 0) { Fail 'apksigner 校验失败' }
    $certLine = $certOutput | Where-Object { $_ -match 'certificate SHA-256 digest:' } | Select-Object -First 1
    if (-not $certLine) { Fail '无法读取 APK 签名证书' }
    $signerSha256 = ($certLine -replace '^.*certificate SHA-256 digest:\s*', '').Trim().ToLowerInvariant()
    if ($signerSha256 -ne $expectedSignerSha256.ToLowerInvariant()) {
        Fail "APK 签名证书不匹配：$signerSha256"
    }

    return [ordered]@{
        packageName = $apkPackage
        versionName = $apkName
        versionCode = $apkCode
        minSdk = $minSdk
        sizeBytes = $sizeBytes
        sha256 = $sha256
        signerSha256 = $signerSha256
    }
}

function Assert-SignedManifestFile(
    [string] $manifestPath,
    [string] $sigPath,
    [string] $publicKeyFile,
    [string] $expectedPackageName,
    [int] $minVersionCode = 1
) {
    if (-not (Test-Path -LiteralPath $manifestPath -PathType Leaf)) { Fail "清单文件不存在：$manifestPath" }
    if (-not (Test-Path -LiteralPath $sigPath -PathType Leaf)) { Fail "签名文件不存在：$sigPath" }
    if (-not (Test-Path -LiteralPath $publicKeyFile -PathType Leaf)) { Fail "公钥文件不存在：$publicKeyFile" }

    $manifestBytes = [IO.File]::ReadAllBytes($manifestPath)
    $sigBytes = [IO.File]::ReadAllBytes($sigPath)
    if ($manifestBytes.Length -eq 0 -or $manifestBytes.Length -gt $script:MaxManifestBytes) {
        Fail "清单大小越界：$($manifestBytes.Length) ($manifestPath)"
    }
    if ($sigBytes.Length -lt 64 -or $sigBytes.Length -gt $script:MaxSigBytes) {
        Fail "签名大小越界：$($sigBytes.Length) ($sigPath)"
    }

    $pubDer = [Convert]::FromBase64String((Get-Content -LiteralPath $publicKeyFile -Raw).Trim())
    $ecdsa = [Security.Cryptography.ECDsa]::Create()
    try {
        [int]$read = 0
        $ecdsa.ImportSubjectPublicKeyInfo($pubDer, [ref]$read)
        $verified = $ecdsa.VerifyData(
            $manifestBytes,
            $sigBytes,
            [Security.Cryptography.HashAlgorithmName]::SHA256,
            [Security.Cryptography.DSASignatureFormat]::Rfc3279DerSequence
        )
        if (-not $verified) {
            Fail "清单原始 UTF-8 字节 ECDSA P-256 验签失败：$manifestPath"
        }
    } finally {
        $ecdsa.Dispose()
    }

    $jsonText = [Text.UTF8Encoding]::new($false, $true).GetString($manifestBytes)
    $doc = [System.Text.Json.JsonDocument]::Parse($jsonText)
    try {
        $root = $doc.RootElement
        if ($root.ValueKind -ne [System.Text.Json.JsonValueKind]::Object) {
            Fail "清单根节点必须为 JSON 对象：$manifestPath"
        }
        $requiredKeys = @(
            'schemaVersion', 'packageName', 'versionName', 'versionCode', 'minSdk',
            'tag', 'assetName', 'sizeBytes', 'sha256', 'publishedAt', 'notes'
        )
        $parsed = @{}
        foreach ($prop in $root.EnumerateObject()) {
            if ($prop.Name -notin $requiredKeys) { Fail "清单包含未知字段 '$($prop.Name)'：$manifestPath" }
            $parsed[$prop.Name] = $prop.Value
        }
        foreach ($k in $requiredKeys) {
            if (-not $parsed.ContainsKey($k)) { Fail "清单缺少字段 '$k'：$manifestPath" }
        }
        $schemaVer = $parsed['schemaVersion'].GetInt32()
        if ($schemaVer -ne 1) { Fail "schemaVersion 非法：$schemaVer" }
        $pkg = $parsed['packageName'].GetString()
        if ($pkg -ne $expectedPackageName) {
            Fail "清单 packageName='$pkg'，期望 '$expectedPackageName' ($manifestPath)"
        }
        $verName = $parsed['versionName'].GetString()
        $verCode = $parsed['versionCode'].GetInt32()
        $minSdkVal = $parsed['minSdk'].GetInt32()
        if ($verCode -lt $minVersionCode) { Fail "清单 versionCode=$verCode 低于要求 $minVersionCode" }
        if ($parsed['tag'].GetString() -ne "v$verName") { Fail "清单 tag='$($parsed['tag'].GetString())' 与 versionName='$verName' 不匹配" }
        if ($parsed['assetName'].GetString() -ne "UPC-Pocket-$verName.apk") {
            Fail "清单 assetName='$($parsed['assetName'].GetString())' 与 versionName='$verName' 不匹配"
        }
        $declaredSize = $parsed['sizeBytes'].GetInt64()
        if ($declaredSize -lt $script:MinApkBytes -or $declaredSize -gt $script:MaxApkBytes) {
            Fail "清单 sizeBytes 越界：$declaredSize"
        }
        $sha = $parsed['sha256'].GetString()
        if ($sha -cnotmatch '^[0-9a-f]{64}$') {
            Fail '清单 sha256 必须为 64 位小写 hex'
        }
        $pubAt = $parsed['publishedAt'].GetString()
        if ($pubAt -notmatch '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$') {
            Fail "清单 publishedAt 格式非法：$pubAt"
        }
        if ($parsed['notes'].ValueKind -ne [System.Text.Json.JsonValueKind]::Array) {
            Fail '清单 notes 必须为数组'
        }
        $notesList = @($parsed['notes'].EnumerateArray() | ForEach-Object { $_.GetString() })
        if ($notesList.Count -lt 3 -or $notesList.Count -gt 5) {
            Fail "清单 notes 条数必须在 3..5 之间（实际 $($notesList.Count)）"
        }
        return [ordered]@{
            schemaVersion = $schemaVer
            packageName = $pkg
            versionName = $verName
            versionCode = $verCode
            minSdk = $minSdkVal
            tag = $parsed['tag'].GetString()
            assetName = $parsed['assetName'].GetString()
            sizeBytes = $declaredSize
            sha256 = $sha
            publishedAt = $pubAt
            notes = $notesList
        }
    } finally {
        $doc.Dispose()
    }
}

function Assert-FrozenLegacyAssets([string] $manifestPath, [string] $sigPath, [string] $publicKeyFile) {
    $paths = @{ 'update.json' = $manifestPath; 'update.sig' = $sigPath }
    foreach ($entry in $script:FrozenLegacyChecksums.GetEnumerator()) {
        $path = $paths[$entry.Key]
        if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
            Fail "缺少 2.0.3 (24) 旧线附件：$($entry.Key)"
        }
        if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $entry.Value) {
            Fail "旧线附件 $($entry.Key) 必须与已发布 2.0.3 (24) 的原字节一致"
        }
    }
    Assert-SignedManifestFile `
        -manifestPath $manifestPath `
        -sigPath $sigPath `
        -publicKeyFile $publicKeyFile `
        -expectedPackageName $script:LegacyPackageName `
        -minVersionCode 24 | Out-Null
}

function Assert-ApkMatchesSignedManifest(
    [System.Collections.IDictionary] $apkMeta,
    [System.Collections.IDictionary] $nextManifest
) {
    if ([int]$apkMeta.minSdk -ne [int]$nextManifest['minSdk']) {
        Fail "APK minSdk ($($apkMeta.minSdk)) 与 update-next.json ($($nextManifest['minSdk'])) 不一致"
    }
    if ([long]$apkMeta.sizeBytes -ne [long]$nextManifest['sizeBytes']) {
        Fail "APK 实际字节 ($($apkMeta.sizeBytes)) 与 update-next.json ($($nextManifest['sizeBytes'])) 不一致"
    }
    if ($apkMeta.sha256 -ne [string]$nextManifest['sha256']) {
        Fail "APK SHA-256 与 update-next.json 不一致"
    }
}

function Assert-PreparedReleaseDirectory(
    [string] $dir,
    [string] $publicKeyFile,
    [string] $expectedSignerSha256,
    [bool] $requireLatestLegacyAssets,
    [string] $legacyPubKeyFile = $publicKeyFile,
    [string] $pqPublicKeyFile = $script:DefaultPqPublicKeyFile
) {
    if (-not (Test-Path -LiteralPath $dir -PathType Container)) {
        Fail "待校验发布目录不存在：$dir"
    }
    $nextManifestPath = Join-Path $dir 'update-next.json'
    $nextSigPath = Join-Path $dir 'update-next.sig'
    $nextPqSigPath = Join-Path $dir 'update-next.mldsa.sig'
    $nextManifest = Assert-SignedManifestFile `
        -manifestPath $nextManifestPath `
        -sigPath $nextSigPath `
        -publicKeyFile $publicKeyFile `
        -expectedPackageName $script:NewPackageName

    $requirePq = ([int]$nextManifest['versionCode'] -ge $script:PqRequiredMinVersionCode) -or (Test-Path -LiteralPath $nextPqSigPath -PathType Leaf)
    if ($requirePq) {
        Assert-PqSignedManifestFile `
            -manifestPath $nextManifestPath `
            -pqSigPath $nextPqSigPath `
            -pqPublicKeyFile $pqPublicKeyFile
    }

    $apkName = [string]$nextManifest['assetName']
    $apkPath = Join-Path $dir $apkName
    $apkMeta = Test-ApkArtifact `
        -apkPath $apkPath `
        -expectedPackage $script:NewPackageName `
        -expectedVersionName ([string]$nextManifest['versionName']) `
        -expectedVersionCode ([int]$nextManifest['versionCode']) `
        -expectedSignerSha256 $expectedSignerSha256

    Assert-ApkMatchesSignedManifest -apkMeta $apkMeta -nextManifest $nextManifest

    $expectedChecksums = [ordered]@{
        $apkName = $apkMeta.sha256
        'update-next.json' = (Get-FileHash -LiteralPath $nextManifestPath -Algorithm SHA256).Hash.ToLowerInvariant()
        'update-next.sig' = (Get-FileHash -LiteralPath $nextSigPath -Algorithm SHA256).Hash.ToLowerInvariant()
    }
    if ($requirePq) {
        $expectedChecksums['update-next.mldsa.sig'] = (Get-FileHash -LiteralPath $nextPqSigPath -Algorithm SHA256).Hash.ToLowerInvariant()
    }

    if ($requireLatestLegacyAssets) {
        $legacyJsonPath = Join-Path $dir 'update.json'
        $legacySigPath = Join-Path $dir 'update.sig'
        Assert-FrozenLegacyAssets `
            -manifestPath $legacyJsonPath `
            -sigPath $legacySigPath `
            -publicKeyFile $legacyPubKeyFile
        foreach ($entry in $script:FrozenLegacyChecksums.GetEnumerator()) {
            $expectedChecksums[$entry.Key] = $entry.Value
        }
    }

    $sumsPath = Join-Path $dir 'SHA256SUMS.txt'
    if (-not (Test-Path -LiteralPath $sumsPath -PathType Leaf)) {
        Fail "缺少 SHA256SUMS.txt：$sumsPath"
    }
    $actualSums = @{}
    foreach ($line in (Get-Content -LiteralPath $sumsPath -Encoding utf8)) {
        if (-not $line.Trim()) { continue }
        if ($line -notmatch '^([0-9a-f]{64})  (\S+)$') {
            Fail "SHA256SUMS.txt 行格式非法：$line"
        }
        $actualSums[$Matches[2]] = $Matches[1]
    }
    foreach ($entry in $expectedChecksums.GetEnumerator()) {
        if (-not $actualSums.ContainsKey($entry.Key)) {
            Fail "SHA256SUMS.txt 缺少条目：$($entry.Key)"
        }
        if ($actualSums[$entry.Key] -ne $entry.Value) {
            Fail "SHA256SUMS.txt 校验值不匹配：$($entry.Key)"
        }
    }
    return $nextManifest
}

if ($PSCmdlet.ParameterSetName -eq 'Library') {
    return
}

$trustedPublicKeyFile = if ($ExpectedPublicKeyFile) {
    (Resolve-Path -LiteralPath $ExpectedPublicKeyFile -ErrorAction Stop).Path
} else {
    $script:DefaultPublicKeyFile
}
if (-not (Test-Path -LiteralPath $trustedPublicKeyFile -PathType Leaf)) {
    Fail '缺少更新公钥文件'
}
$trustedLegacyPublicKeyFile = if ($LegacyPublicKeyFile) {
    (Resolve-Path -LiteralPath $LegacyPublicKeyFile -ErrorAction Stop).Path
} else {
    $script:DefaultPublicKeyFile
}
$trustedPqPublicKeyFile = if ($ExpectedPqPublicKeyFile) {
    (Resolve-Path -LiteralPath $ExpectedPqPublicKeyFile -ErrorAction Stop).Path
} else {
    $script:DefaultPqPublicKeyFile
}

if ($PSCmdlet.ParameterSetName -eq 'VerifyPrepared') {
    $verified = Assert-PreparedReleaseDirectory `
        -dir $VerifyPreparedDirectory `
        -publicKeyFile $trustedPublicKeyFile `
        -expectedSignerSha256 $ExpectedSignerSha256 `
        -requireLatestLegacyAssets ([bool]$Latest) `
        -legacyPubKeyFile $trustedLegacyPublicKeyFile `
        -pqPublicKeyFile $trustedPqPublicKeyFile
    Write-Host "UPC Pocket release directory VERIFIED (latest=$($Latest.IsPresent)): $($verified['packageName']) $($verified['versionName']) ($($verified['versionCode']))"
    return
}

if (-not (Test-Path -LiteralPath $NotesPath -PathType Leaf)) { Fail "更新说明不存在：$NotesPath" }
if ($VersionName -notmatch '^[0-9]+(\.[0-9]+){1,3}(-[0-9A-Za-z.-]{1,32})?$') {
    Fail 'VersionName 格式非法'
}
if ($VersionCode -le 0) { Fail 'VersionCode 必须为正整数' }
if ($Tag -ne "v$VersionName") { Fail 'Tag 必须严格等于 v<VersionName>' }
if (-not $PublishedAt) {
    $PublishedAt = [DateTimeOffset]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
}
if ($PublishedAt -notmatch '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$') {
    Fail 'PublishedAt 必须是 UTC yyyy-MM-ddTHH:mm:ssZ'
}

if ($Latest) {
    if (-not $LegacyUpdateJson -or -not (Test-Path -LiteralPath $LegacyUpdateJson -PathType Leaf)) {
        Fail '使用 -Latest 时必须提供旧更新线路原字节 update.json（-LegacyUpdateJson）'
    }
    if (-not $LegacyUpdateSig -or -not (Test-Path -LiteralPath $LegacyUpdateSig -PathType Leaf)) {
        Fail '使用 -Latest 时必须提供旧更新线路原字节 update.sig（-LegacyUpdateSig）'
    }
    if ([IO.Path]::GetFileName($LegacyUpdateJson) -ne 'update.json') {
        Fail "LegacyUpdateJson 文件名必须为 update.json：$LegacyUpdateJson"
    }
    if ([IO.Path]::GetFileName($LegacyUpdateSig) -ne 'update.sig') {
        Fail "LegacyUpdateSig 文件名必须为 update.sig：$LegacyUpdateSig"
    }
    Assert-FrozenLegacyAssets `
        -manifestPath $LegacyUpdateJson `
        -sigPath $LegacyUpdateSig `
        -publicKeyFile $trustedLegacyPublicKeyFile
}

$apkMeta = Test-ApkArtifact `
    -apkPath $Apk `
    -expectedPackage $script:NewPackageName `
    -expectedVersionName $VersionName `
    -expectedVersionCode $VersionCode `
    -expectedSignerSha256 $ExpectedSignerSha256

$notes = Get-Content -LiteralPath $NotesPath -Encoding utf8 |
    ForEach-Object { $_.TrimEnd("`r") } |
    Where-Object { $_.Trim().Length -gt 0 }
if ($notes.Count -lt 3 -or $notes.Count -gt 5) { Fail '更新说明必须为 3–5 条纯文本' }
$totalChars = 0
foreach ($note in $notes) {
    if ($note.Length -gt 180 -or $note -ne $note.Trim()) { Fail "更新说明长度/首尾空格非法：$note" }
    if ($note -match '[\x00-\x1f\x7f]') { Fail '更新说明不能包含控制字符/换行' }
    $totalChars += $note.Length
}
if ($totalChars -gt 900) { Fail '更新说明总长度超限' }

$manifest = [ordered]@{
    schemaVersion = 1
    packageName = $script:NewPackageName
    versionName = $VersionName
    versionCode = $VersionCode
    minSdk = $apkMeta.minSdk
    tag = $Tag
    assetName = "UPC-Pocket-$VersionName.apk"
    sizeBytes = $apkMeta.sizeBytes
    sha256 = $apkMeta.sha256
    publishedAt = $PublishedAt
    notes = @($notes)
}
$json = $manifest | ConvertTo-Json -Depth 4
$json = ($json -replace "`r`n", "`n") + "`n"
$manifestBytes = [Text.UTF8Encoding]::new($false).GetBytes($json)

$privateKeyPath = $env:UPCPOCKET_UPDATE_PRIVATE_KEY
if (-not $privateKeyPath) { Fail '请设置 UPCPOCKET_UPDATE_PRIVATE_KEY（仓库外私钥路径）' }
if (-not (Test-Path -LiteralPath $privateKeyPath -PathType Leaf)) { Fail '更新私钥不存在' }
$ecdsa = [Security.Cryptography.ECDsa]::Create()
try {
    $ecdsa.ImportFromPem([IO.File]::ReadAllText($privateKeyPath))
    $publicDer = $ecdsa.ExportSubjectPublicKeyInfo()
    $publicB64 = [Convert]::ToBase64String($publicDer)
    $repoPublicB64 = (Get-Content -LiteralPath $trustedPublicKeyFile -Raw).Trim()
    if ($publicB64 -ne $repoPublicB64) {
        Fail '私钥对应的公钥与目标公钥文件不一致'
    }
    $signature = $ecdsa.SignData(
        $manifestBytes,
        [Security.Cryptography.HashAlgorithmName]::SHA256,
        [Security.Cryptography.DSASignatureFormat]::Rfc3279DerSequence
    )
    if ($signature.Length -lt 64 -or $signature.Length -gt 72) {
        Fail "签名 DER 长度异常：$($signature.Length)"
    }
} finally {
    $ecdsa.Dispose()
}

if (Test-Path -LiteralPath $OutputDirectory) {
    $existing = Get-ChildItem -LiteralPath $OutputDirectory -Force -ErrorAction SilentlyContinue
    if ($existing) { Fail "输出目录非空：$OutputDirectory" }
} else {
    New-Item -ItemType Directory -Path $OutputDirectory | Out-Null
}
$apkDestination = Join-Path $OutputDirectory "UPC-Pocket-$VersionName.apk"
$manifestPath = Join-Path $OutputDirectory 'update-next.json'
$signaturePath = Join-Path $OutputDirectory 'update-next.sig'
$pqSignaturePath = Join-Path $OutputDirectory 'update-next.mldsa.sig'
Copy-Item -LiteralPath $Apk -Destination $apkDestination
[IO.File]::WriteAllBytes($manifestPath, $manifestBytes)
[IO.File]::WriteAllBytes($signaturePath, $signature)

$checksumLines = @(
    "$($apkMeta.sha256)  UPC-Pocket-$VersionName.apk",
    "$((Get-FileHash -LiteralPath $manifestPath -Algorithm SHA256).Hash.ToLowerInvariant())  update-next.json",
    "$((Get-FileHash -LiteralPath $signaturePath -Algorithm SHA256).Hash.ToLowerInvariant())  update-next.sig"
)

$pqPrivateKeyPath = $env:UPCPOCKET_UPDATE_PQ_PRIVATE_KEY
$signPq = ($VersionCode -ge $script:PqRequiredMinVersionCode) -or [bool]$pqPrivateKeyPath
if ($signPq) {
    if (-not $pqPrivateKeyPath) { Fail 'versionCode >= 101 必须设置 UPCPOCKET_UPDATE_PQ_PRIVATE_KEY（仓库外 ML-DSA-65 私钥种子路径）' }
    if (-not (Test-Path -LiteralPath $pqPrivateKeyPath -PathType Leaf)) { Fail 'ML-DSA-65 更新私钥不存在' }
    if (-not (Test-Path -LiteralPath $trustedPqPublicKeyFile -PathType Leaf)) { Fail '缺少 ML-DSA-65 公钥文件' }
    $goExe = Resolve-GoExe
    $repoPqPubB64 = (Get-Content -LiteralPath $trustedPqPublicKeyFile -Raw).Trim()
    Push-Location $script:PqSignerDir
    try {
        $derivedPqPubB64 = (& $goExe run . pubkey --private $pqPrivateKeyPath).Trim()
        if ($LASTEXITCODE -ne 0 -or $derivedPqPubB64 -ne $repoPqPubB64) {
            Fail 'ML-DSA-65 私钥对应的公钥与目标公钥文件不一致'
        }
        & $goExe run . sign --private $pqPrivateKeyPath --input $manifestPath --output $pqSignaturePath
        if ($LASTEXITCODE -ne 0) { Fail 'ML-DSA-65 签名生成失败' }
    } finally {
        Pop-Location
    }
    $checksumLines += "$((Get-FileHash -LiteralPath $pqSignaturePath -Algorithm SHA256).Hash.ToLowerInvariant())  update-next.mldsa.sig"
}

if ($Latest) {
    $legacyJsonDest = Join-Path $OutputDirectory 'update.json'
    $legacySigDest = Join-Path $OutputDirectory 'update.sig'
    Copy-Item -LiteralPath $LegacyUpdateJson -Destination $legacyJsonDest
    Copy-Item -LiteralPath $LegacyUpdateSig -Destination $legacySigDest
    $checksumLines += "$((Get-FileHash -LiteralPath $legacyJsonDest -Algorithm SHA256).Hash.ToLowerInvariant())  update.json"
    $checksumLines += "$((Get-FileHash -LiteralPath $legacySigDest -Algorithm SHA256).Hash.ToLowerInvariant())  update.sig"
}

[IO.File]::WriteAllText(
    (Join-Path $OutputDirectory 'SHA256SUMS.txt'),
    ($checksumLines -join "`n") + "`n",
    [Text.UTF8Encoding]::new($false)
)

Assert-PreparedReleaseDirectory `
    -dir $OutputDirectory `
    -publicKeyFile $trustedPublicKeyFile `
    -expectedSignerSha256 $ExpectedSignerSha256 `
    -requireLatestLegacyAssets ([bool]$Latest) `
    -legacyPubKeyFile $trustedLegacyPublicKeyFile `
    -pqPublicKeyFile $trustedPqPublicKeyFile | Out-Null

# 可选独立工具核对；openssl 不在 PATH 时跳过，不影响生成结果。
$openssl = Get-Command openssl -ErrorAction SilentlyContinue
if ($openssl) {
    $publicPem = Join-Path ([IO.Path]::GetTempPath()) ("upcpocket-update-public-" + [Guid]::NewGuid() + '.pem')
    try {
        $pemBody = (Get-Content -LiteralPath $trustedPublicKeyFile -Raw).Trim() -split '(?<=\G.{64})' -join "`n"
        [IO.File]::WriteAllText(
            $publicPem,
            "-----BEGIN PUBLIC KEY-----`n$pemBody`n-----END PUBLIC KEY-----`n",
            [Text.UTF8Encoding]::new($false)
        )
        & $openssl.Source dgst -sha256 -verify $publicPem -signature $signaturePath $manifestPath | Out-Null
        if ($LASTEXITCODE -ne 0) { Fail 'openssl 交叉验签失败' }
    } finally {
        Remove-Item -LiteralPath $publicPem -Force -ErrorAction SilentlyContinue
    }
}

Write-Host 'UPC Pocket update metadata prepared and verified (NOT uploaded):'
Write-Host "  APK        : $apkDestination"
Write-Host "  version    : $VersionName ($VersionCode), minSdk $($apkMeta.minSdk)"
Write-Host "  size       : $($apkMeta.sizeBytes)"
Write-Host "  sha256     : $($apkMeta.sha256)"
Write-Host "  signer     : $($apkMeta.signerSha256)"
Write-Host "  update-next.json      : $manifestPath"
Write-Host "  update-next.sig       : $signaturePath"
if ($signPq) {
    Write-Host "  update-next.mldsa.sig : $pqSignaturePath"
}
if ($Latest) {
    Write-Host "  update.json     : $(Join-Path $OutputDirectory 'update.json')"
    Write-Host "  update.sig      : $(Join-Path $OutputDirectory 'update.sig')"
}
Write-Host '  SHA256SUMS.txt'
