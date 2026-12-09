#requires -Version 5.1
<#
.SYNOPSIS
    Publishes an already built addon jar as a GitHub release.

.DESCRIPTION
    Nothing is compiled here. The script takes a ready jar from build\libs, makes
    sure version.txt matches, commits it, creates the annotated tag v<version>,
    pushes the branch and the tag, and creates the GitHub release with the jar
    attached and notes generated from the git log.

    Gradle is never started: build the jar beforehand (build_and_install.bat, or
    $env:IS_RELEASE='true'; .\gradlew.bat build --offline).

.PARAMETER Version
    Version to publish, for example 1.2.0. The leading "v" is optional.
    Default: the content of version.txt.

.PARAMETER DryRun
    Print the whole plan and change nothing: no version.txt write, no commit,
    no tag, no push, no release.

.PARAMETER SkipPush
    Create the local commit and tag, then print the push and gh commands
    instead of touching the network.

.EXAMPLE
    release.bat
    release.bat 1.2.0
    release.bat 1.2.0 -DryRun
    release.bat 1.2.0 -SkipPush
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)][string]$Version = '',
    [switch]$DryRun,
    [switch]$SkipPush
)

$ErrorActionPreference = 'Stop'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Fail([string]$Message) {
    Write-Host ''
    Write-Host "[ERROR] $Message" -ForegroundColor Red
    exit 1
}

function Warn([string]$Message) {
    Write-Host "[WARN] $Message" -ForegroundColor Yellow
}

function Step([string]$Message) {
    Write-Host ''
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Show([string]$Message) {
    Write-Host "    $Message" -ForegroundColor DarkGray
}

# Runs a native command without letting its stderr trip $ErrorActionPreference=Stop
# (PowerShell 5.1 turns a redirected stderr line into a terminating error).
# Everything goes to the console; only the exit code is returned.
function Invoke-Shown {
    param([string]$Exe, [string[]]$Arguments)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        # stderr must be printed as plain text: an ErrorRecord from a native command
        # is rendered with a PowerShell stack dump, which looks like a crash.
        & $Exe @Arguments 2>&1 | ForEach-Object {
            if ($_ -is [System.Management.Automation.ErrorRecord]) {
                Write-Host $_.Exception.Message
            }
            else {
                Write-Host $_
            }
        }
        return $LASTEXITCODE
    }
    finally { $ErrorActionPreference = $previous }
}

# Same, but stdout is captured and stderr is dropped.
function Invoke-Captured {
    param([string]$Exe, [string[]]$Arguments)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $lines = @(& $Exe @Arguments 2>$null)
        $code = $LASTEXITCODE
    }
    finally { $ErrorActionPreference = $previous }
    return [pscustomobject]@{ Code = $code; Lines = $lines }
}

# ---------------------------------------------------------------------------
# Repository and version
# ---------------------------------------------------------------------------
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

if (-not (Test-Path (Join-Path $repoRoot '.git'))) {
    Fail "Not a git repository: $repoRoot"
}

$versionFile = Join-Path $repoRoot 'version.txt'
$fileVersion = ''
if (Test-Path $versionFile) {
    $fileVersion = ([System.IO.File]::ReadAllText($versionFile) -replace "[\r\n]", '').Trim()
}

if (-not $Version) { $Version = $fileVersion }
if (-not $Version) {
    Fail 'No version. Pass it as an argument (release.bat 1.2.0) or fill version.txt.'
}

$Version = ($Version.Trim() -replace '^[vV](?=\d)', '')
if ($Version -notmatch '^\d+\.\d+\.\d+([-.+][0-9A-Za-z.\-]+)?$') {
    Fail "Version '$Version' is not semver (expected 1.2.3 or 1.2.3-beta.1)."
}
$tag = "v$Version"

Write-Host "Releasing $tag from $repoRoot"
if ($DryRun) { Warn 'Dry run: nothing will be committed, tagged, pushed or published.' }

# ---------------------------------------------------------------------------
# The jar
# ---------------------------------------------------------------------------
Step 'Looking for the jar in build\libs'

$libsDir = Join-Path $repoRoot 'build\libs'
if (-not (Test-Path $libsDir)) {
    Fail 'build\libs does not exist. Build the jar first: build_and_install.bat (or IS_RELEASE=true gradlew build --offline).'
}

$jars = @(Get-ChildItem -Path $libsDir -Filter 'NarutoModAddon-*-universal.jar' -File |
    Sort-Object LastWriteTime -Descending)
if ($jars.Count -eq 0) {
    Fail 'No NarutoModAddon-*-universal.jar in build\libs. Build the jar first.'
}

$expectedJar = "NarutoModAddon-1.20-$Version-universal.jar"
$jar = $jars | Where-Object { $_.Name -eq $expectedJar } | Select-Object -First 1

if (-not $jar) {
    Fail ("Release jar not found: build\libs\$expectedJar`n" +
        "    This is not the snapshot jar - build the release one first:`n" +
        "        `$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; `$env:IS_RELEASE='true'`n" +
        "        .\gradlew.bat build --offline`n" +
        "    Newest jar in build\libs right now: $($jars[0].Name) ($($jars[0].LastWriteTime))")
}

# A snapshot build made after the release jar leaves a stale file with the right name. Publishing
# it would ship an older build under the new version: exactly the trap of a forgotten IS_RELEASE.
$newer = $jars | Where-Object { $_.FullName -ne $jar.FullName -and $_.LastWriteTime -gt $jar.LastWriteTime } |
    Select-Object -First 1
if ($newer) {
    Fail ("The release jar is stale: $($jar.Name) ($($jar.LastWriteTime)) is older than " +
        "$($newer.Name) ($($newer.LastWriteTime)).`n" +
        "    A snapshot build happened after it. Rebuild the release jar:`n" +
        "        `$env:IS_RELEASE='true'; .\gradlew.bat build --offline")
}

Show "$($jar.Name)  ($($jar.LastWriteTime))"

$log = Invoke-Captured 'git' @('log', '-1', '--format=%ct')
if ($log.Code -eq 0 -and $log.Lines.Count -gt 0) {
    $headTime = [DateTimeOffset]::FromUnixTimeSeconds([long]$log.Lines[0]).LocalDateTime
    if ($jar.LastWriteTime -lt $headTime.AddMinutes(-1)) {
        Warn "The jar is older than the last commit ($headTime) - it may miss recent changes."
    }
}

$jarHash = (Get-FileHash -Path $jar.FullName -Algorithm SHA256).Hash
$jarSizeMb = [math]::Round($jar.Length / 1MB, 1)
Show "SHA-256 $jarHash"

# ---------------------------------------------------------------------------
# Git preflight
# ---------------------------------------------------------------------------
Step 'Checking the git state'

$inside = Invoke-Captured 'git' @('rev-parse', '--is-inside-work-tree')
if ($inside.Code -ne 0) { Fail 'This directory is not a git working tree.' }

$branchResult = Invoke-Captured 'git' @('rev-parse', '--abbrev-ref', 'HEAD')
$branch = ''
if ($branchResult.Lines.Count -gt 0) { $branch = $branchResult.Lines[0].Trim() }
if ($branchResult.Code -ne 0 -or -not $branch -or $branch -eq 'HEAD') {
    Fail 'Detached HEAD: check out a branch (main) before releasing.'
}
Show "branch $branch"

$status = Invoke-Captured 'git' @('status', '--porcelain', '--untracked-files=no')
if ($status.Lines.Count -gt 0) {
    Fail ("The working tree has uncommitted changes. Commit or stash them first:`n    " +
        ($status.Lines -join "`n    "))
}

$previousTag = ''
$previous = Invoke-Captured 'git' @('describe', '--tags', '--abbrev=0', '--match', 'v*', 'HEAD')
if ($previous.Code -eq 0 -and $previous.Lines.Count -gt 0) {
    $previousTag = $previous.Lines[0].Trim()
    Show "previous tag $previousTag"
}

$headResult = Invoke-Captured 'git' @('rev-parse', 'HEAD')
$head = ''
if ($headResult.Lines.Count -gt 0) { $head = $headResult.Lines[0].Trim() }

$tagExists = $false
$tagCheck = Invoke-Captured 'git' @('rev-parse', '--quiet', '--verify', "refs/tags/$tag")
if ($tagCheck.Code -eq 0) {
    $tagCommitResult = Invoke-Captured 'git' @('rev-list', '-n', '1', $tag)
    $tagCommit = ''
    if ($tagCommitResult.Lines.Count -gt 0) { $tagCommit = $tagCommitResult.Lines[0].Trim() }
    if ($tagCommit -ne $head) {
        Fail "Tag $tag already exists on $($tagCommit.Substring(0, 8)) but HEAD is $($head.Substring(0, 8)). Pick another version."
    }
    $tagExists = $true
    Warn "Tag $tag already points at HEAD; it will be reused."
}

$remoteResult = Invoke-Captured 'git' @('remote', 'get-url', 'origin')
if ($remoteResult.Code -ne 0 -or $remoteResult.Lines.Count -eq 0) {
    Fail 'There is no "origin" remote. Add one: git remote add origin <url>.'
}
Show "origin $($remoteResult.Lines[0].Trim())"

if (-not $SkipPush) {
    Step 'Checking the GitHub CLI'
    $ghVersion = Invoke-Captured 'gh' @('--version')
    if ($ghVersion.Code -ne 0) { Fail 'gh CLI not found. Install it: winget install GitHub.cli' }

    $ghAuth = Invoke-Captured 'gh' @('auth', 'status')
    if ($ghAuth.Code -ne 0) { Fail 'gh is not authenticated. Run: gh auth login' }
    Show 'authenticated'

    $ghRelease = Invoke-Captured 'gh' @('release', 'view', $tag)
    if ($ghRelease.Code -eq 0) {
        Fail "GitHub release $tag already exists. Delete it (gh release delete $tag --yes --cleanup-tag) or pick another version."
    }
    Show "release $tag does not exist yet"
}

# ---------------------------------------------------------------------------
# version.txt commit
# ---------------------------------------------------------------------------
Step 'Synchronising version.txt'

if ($fileVersion -eq $Version) {
    Show "already $Version"
}
else {
    Show "version.txt: '$fileVersion' -> '$Version'"
    if ($DryRun) {
        Show '[dry-run] write version.txt'
        Show "[dry-run] git add version.txt; git commit -m `"chore(release): $tag`""
    }
    else {
        [System.IO.File]::WriteAllText($versionFile, $Version + "`n", $utf8NoBom)
        $code = Invoke-Shown 'git' @('add', '--', 'version.txt')
        if ($code -ne 0) { Fail 'git add version.txt failed.' }

        $staged = Invoke-Captured 'git' @('diff', '--cached', '--quiet')
        if ($staged.Code -ne 0) {
            $code = Invoke-Shown 'git' @('commit', '-m', "chore(release): $tag")
            if ($code -ne 0) { Fail 'git commit failed. Is user.name/user.email configured?' }
        }
        else {
            Show 'version.txt content is unchanged in git; nothing to commit'
        }
    }
}

# ---------------------------------------------------------------------------
# Tag
# ---------------------------------------------------------------------------
Step "Tagging $tag"

if ($tagExists) {
    Show "tag $tag already at HEAD"
}
elseif ($DryRun) {
    Show "[dry-run] git tag -a $tag -m `"Release $tag`""
}
else {
    $code = Invoke-Shown 'git' @('tag', '-a', $tag, '-m', "Release $tag")
    if ($code -ne 0) { Fail "git tag $tag failed." }
    Show 'tag created'
}

# ---------------------------------------------------------------------------
# Notes
# ---------------------------------------------------------------------------
Step 'Building the release notes'

$notesDir = Join-Path $repoRoot 'tmp'
if (-not (Test-Path $notesDir)) { $null = New-Item -ItemType Directory -Path $notesDir }
$notesPath = Join-Path $notesDir 'release-notes.md'

$logArgs = @('log', '--no-merges', '--pretty=format:- %s')
if ($previousTag) {
    $logArgs += "$previousTag..HEAD"
    $heading = "Changes since $previousTag"
}
else {
    $logArgs += @('-40', 'HEAD')
    $heading = 'Recent changes'
}
$logResult = Invoke-Captured 'git' $logArgs
$commitLines = @($logResult.Lines)
if ($commitLines.Count -eq 0) { $commitLines = @('- (no commits)') }

$notesBody = "Minecraft Forge 1.20.1 - Naruto Mod Addon $tag`n`n" +
    "$heading`n`n" +
    ($commitLines -join "`n") + "`n`n" +
    "Jar: $($jar.Name) ($jarSizeMb MB)`n" +
    "SHA-256: $jarHash`n"

if ($DryRun) {
    Show "[dry-run] write $notesPath"
}
else {
    [System.IO.File]::WriteAllText($notesPath, $notesBody, $utf8NoBom)
    Show $notesPath
}

# ---------------------------------------------------------------------------
# Push and publish
# ---------------------------------------------------------------------------
$pushBranch = "git push origin $branch"
$pushTag = "git push origin $tag"
$ghCommand = "gh release create $tag `"$($jar.FullName)`" --title `"$tag`" --notes-file `"$notesPath`" --verify-tag"

if ($SkipPush) {
    Step 'Skipped the network steps. Run these manually:'
    Show $pushBranch
    Show $pushTag
    Show $ghCommand
    exit 0
}

Step "Pushing $branch and $tag to origin"
if ($DryRun) {
    Show "[dry-run] $pushBranch"
    Show "[dry-run] $pushTag"
}
else {
    $code = Invoke-Shown 'git' @('push', 'origin', $branch)
    if ($code -ne 0) { Fail "git push origin $branch failed." }

    $code = Invoke-Shown 'git' @('push', 'origin', $tag)
    if ($code -ne 0) { Fail "git push origin $tag failed. The branch is pushed; fix the problem and retry the tag push." }
}

Step "Creating the GitHub release $tag"
if ($DryRun) {
    Show "[dry-run] $ghCommand"
    Write-Host ''
    Write-Host 'Dry run finished. Nothing was changed.' -ForegroundColor Green
    exit 0
}

$releaseUrl = Invoke-Captured 'gh' @('release', 'create', $tag, $jar.FullName,
    '--title', $tag, '--notes-file', $notesPath, '--verify-tag')
if ($releaseUrl.Code -ne 0) {
    Write-Host ''
    Warn 'The commit and the tag are already published, so nothing is lost.'
    Warn 'Fix the problem and finish with:'
    Show "gh release create $tag `"$($jar.FullName)`" --title `"$tag`" --notes-file `"$notesPath`" --verify-tag"
    Fail 'gh release create failed.'
}

Write-Host ''
Write-Host "Published $tag" -ForegroundColor Green
foreach ($line in $releaseUrl.Lines) {
    if ($line) { Write-Host "    $line" -ForegroundColor Green }
}
Write-Host "    jar: $($jar.Name) ($jarSizeMb MB)"
