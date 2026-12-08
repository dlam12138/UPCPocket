#Requires -Version 7.0
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repoRoot = Split-Path -Parent $PSScriptRoot
$releaseScript = Join-Path $repoRoot 'tools\release_update.ps1'

function Assert-Throws([string] $name, [scriptblock] $block) {
    $threw = $false
    try {
        & $block
    } catch {
        $threw = $true
    }
    if (-not $threw) {
        throw "Test '$name' FAILED: expected an error to be thrown"
    }
    Write-Host "PASS: $name"
}

function Assert-True([string] $name, [bool] $condition) {
    if (-not $condition) {
        throw "Test '$name' FAILED"
    }
    Write-Host "PASS: $name"
}

# Load library functions from release_update.ps1 cleanly
. $releaseScript -LoadFunctionsOnly

# 1. Debuggable / testOnly / instrumentation APK checks must reject unsafe APKs
Assert-Throws 'reject application-debuggable badging' {
    Assert-ApkNotDebugOrTest -badgingLines @("package: name='com.upcpocket.next'", 'application-debuggable') -manifestXmlTreeLines @()
}
Assert-Throws 'reject testOnly badging' {
    Assert-ApkNotDebugOrTest -badgingLines @("package: name='com.upcpocket.next'", "testOnly='-1'") -manifestXmlTreeLines @()
}
Assert-Throws 'reject xmltree android:debuggable=true' {
    Assert-ApkNotDebugOrTest -badgingLines @("package: name='com.upcpocket.next'") -manifestXmlTreeLines @('A: android:debuggable(0x0101000f)=(type 0x12)0xffffffff')
}
Assert-Throws 'reject xmltree android:testOnly=true' {
    Assert-ApkNotDebugOrTest -badgingLines @("package: name='com.upcpocket.next'") -manifestXmlTreeLines @('A: android:testOnly(0x01010272)=(type 0x12)0x1')
}
Assert-Throws 'reject instrumentation element in manifest' {
    Assert-ApkNotDebugOrTest -badgingLines @("package: name='com.upcpocket.next'") -manifestXmlTreeLines @('  E: instrumentation (line=12)')
}
Assert-ApkNotDebugOrTest -badgingLines @("package: name='com.upcpocket.next'", "sdkVersion:'31'") -manifestXmlTreeLines @('  E: application (line=10)')
Write-Host 'PASS: accept clean release manifest attributes'

# 2. Verify real debug APK built in repo is rejected by Test-ApkArtifact (if present)
$debugApk = Join-Path $repoRoot 'app\build\outputs\apk\debug\app-debug.apk'
if (Test-Path -LiteralPath $debugApk -PathType Leaf) {
    $tempDir = Join-Path ([IO.Path]::GetTempPath()) ('upcpocket-dbg-test-' + [Guid]::NewGuid())
    New-Item -ItemType Directory -Path $tempDir | Out-Null
    try {
        $copiedDebug = Join-Path $tempDir 'UPC-Pocket-2.1.1.apk'
        Copy-Item -LiteralPath $debugApk -Destination $copiedDebug
        Assert-Throws 'reject actual app-debug.apk' {
            Test-ApkArtifact `
                -apkPath $copiedDebug `
                -expectedPackage 'com.upcpocket.next' `
                -expectedVersionName '2.1.1' `
                -expectedVersionCode 45 `
                -expectedSignerSha256 '0000000000000000000000000000000000000000000000000000000000000000'
        }
    } finally {
        Remove-Item -LiteralPath $tempDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}

# 3. Verify legacy update.json / update.sig original-byte signature & schema checks
$prodLegacyJson = Join-Path $repoRoot 'app\src\test\resources\updates\production-update.json'
$prodLegacySig = Join-Path $repoRoot 'app\src\test\resources\updates\production-update.sig'
$prodPubKey = Join-Path $repoRoot 'docs\updates\upcpocket-update-public-key.b64'

$verifiedLegacy = Assert-SignedManifestFile `
    -manifestPath $prodLegacyJson `
    -sigPath $prodLegacySig `
    -publicKeyFile $prodPubKey `
    -expectedPackageName 'com.upcpocket.app' `
    -minVersionCode 22
Assert-True 'production legacy manifest parsed as com.upcpocket.app' ($verifiedLegacy['packageName'] -eq 'com.upcpocket.app')

Assert-Throws 'reject wrong packageName on legacy update.json' {
    Assert-SignedManifestFile `
        -manifestPath $prodLegacyJson `
        -sigPath $prodLegacySig `
        -publicKeyFile $prodPubKey `
        -expectedPackageName 'com.upcpocket.next' `
        -minVersionCode 22
}

$fixtureJson = Join-Path $repoRoot 'app\src\test\resources\updates\fixture-update.json'
$fixtureSig = Join-Path $repoRoot 'app\src\test\resources\updates\fixture-update.sig'
$fixtureKey = Join-Path $repoRoot 'app\src\test\resources\updates\fixture-update-public-key.b64'
Assert-Throws 'reject mismatched public key on fixture update.json' {
    Assert-SignedManifestFile `
        -manifestPath $fixtureJson `
        -sigPath $fixtureSig `
        -publicKeyFile $prodPubKey `
        -expectedPackageName 'com.upcpocket.app'
}
$verifiedFixture = Assert-SignedManifestFile `
    -manifestPath $fixtureJson `
    -sigPath $fixtureSig `
    -publicKeyFile $fixtureKey `
    -expectedPackageName 'com.upcpocket.app'
Assert-True 'fixture manifest verifies with fixture key' ($verifiedFixture['packageName'] -eq 'com.upcpocket.app')

# Compare APK metadata to the verified fixture without creating or signing an APK.
$fixtureApkMeta = [ordered]@{
    minSdk = $verifiedFixture['minSdk']
    sizeBytes = $verifiedFixture['sizeBytes']
    sha256 = $verifiedFixture['sha256']
}
Assert-ApkMatchesSignedManifest -apkMeta $fixtureApkMeta -nextManifest $verifiedFixture
Write-Host 'PASS: accept matching APK and signed manifest metadata'
$fixtureApkMeta.minSdk += 1
Assert-Throws 'reject APK minSdk different from the signed manifest with equal size and hash' {
    Assert-ApkMatchesSignedManifest -apkMeta $fixtureApkMeta -nextManifest $verifiedFixture
}

# Frozen fixtures are the original public v2.0.3 release assets.
$frozenDir = Join-Path $PSScriptRoot 'testdata/release/v2.0.3'
$frozenJson = Join-Path $frozenDir 'update.json'
$frozenSig = Join-Path $frozenDir 'update.sig'
Assert-FrozenLegacyAssets $frozenJson $frozenSig $prodPubKey
Write-Host 'PASS: accept original v2.0.3 legacy assets'
Assert-Throws 'reject other legitimately signed legacy manifest and signature' {
    Assert-FrozenLegacyAssets $prodLegacyJson $prodLegacySig $prodPubKey
}
Assert-Throws 'reject different signature for frozen manifest' {
    Assert-FrozenLegacyAssets $frozenJson $prodLegacySig $prodPubKey
}

# 4. Verify CLI rejects -Latest when legacy update.json/update.sig are missing
$notesTmp = Join-Path ([IO.Path]::GetTempPath()) ('upcpocket-notes-' + [Guid]::NewGuid() + '.txt')
$outTmp = Join-Path ([IO.Path]::GetTempPath()) ('upcpocket-out-' + [Guid]::NewGuid())
[IO.File]::WriteAllText($notesTmp, "修复一`n修复二`n修复三`n", [Text.UTF8Encoding]::new($false))
try {
    $threwLatest = $false
    try {
        & $releaseScript `
            -Apk $debugApk `
            -VersionName '2.1.1' `
            -VersionCode 45 `
            -NotesPath $notesTmp `
            -OutputDirectory $outTmp `
            -Latest | Out-Null
    } catch {
        $threwLatest = $true
    }
    Assert-True 'CLI rejects -Latest without LegacyUpdateJson/LegacyUpdateSig' $threwLatest
} finally {
    Remove-Item -LiteralPath $notesTmp -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $outTmp -Recurse -Force -ErrorAction SilentlyContinue
}

Write-Host 'ALL release_update checks PASSED.'
