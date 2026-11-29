<#
.SYNOPSIS
    Collects the Corresponding Source of the GPL binaries Megh ships, for
    attaching to a release (GPL-3.0 section 6). See THIRD_PARTY_NOTICES.md.

.DESCRIPTION
    The TV app bundles two prebuilt native libraries:
      - dev.jdtech.mpv:libmpv           (mpv + FFmpeg + the libraries below, statically linked)
      - org.jellyfin.media3:media3-ffmpeg-decoder (FFmpeg audio decoders + Media3 JNI glue)
    This script fetches every source those binaries were built from, at the
    exact revisions pinned by their build scripts, and packs each one as
    <name>-<version>.tar.gz with SHA256SUMS and SOURCES.md.

    Keep $Sources in sync when bumping `libmpv` or `media3-ffmpeg-decoder` in
    gradle/libs.versions.toml:
      - libmpv-android: buildscripts/include/depinfo.sh at the new tag
      - jellyfin-androidx-media: the `ffmpeg` and `media` submodule commits at the new tag

    Needs git and tar on PATH (both ship with Windows 10+ / any Linux CI;
    run with pwsh on Linux).

.PARAMETER OutDir
    Where the archives go. Default: build/gpl-sources (git-ignored).

.PARAMETER Check
    Only verify that every tag and tarball still exists upstream. Fast; no clone.

.PARAMETER Only
    Fetch just these component names (e.g. -Only lua,libass).

.EXAMPLE
    pwsh scripts/fetch-gpl-sources.ps1 -Check
    pwsh scripts/fetch-gpl-sources.ps1
#>
param(
    [string]$OutDir = (Join-Path $PSScriptRoot "..\build\gpl-sources"),
    [switch]$Check,
    [string[]]$Only
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"

# Ref is a tag name, or a full commit SHA (GitHub hosts only: they allow fetching by SHA).
$Sources = @(
    # --- dev.jdtech.mpv:libmpv 1.0.0 (versions from buildscripts/include/depinfo.sh @ v1.0.0) ---
    @{ Name = "libmpv-android"; Version = "1.0.0";     Git = "https://github.com/jarnedemeulemeester/libmpv-android.git"; Ref = "v1.0.0";      License = "MIT (wrapper, build scripts)"; For = "libmpv" }
    @{ Name = "mpv";            Version = "0.41.0";    Git = "https://github.com/mpv-player/mpv.git";                      Ref = "v0.41.0";     License = "GPL-2.0-or-later";             For = "libmpv" }
    @{ Name = "ffmpeg";         Version = "8.1";       Git = "https://github.com/FFmpeg/FFmpeg.git";                       Ref = "n8.1";        License = "GPL-3.0-or-later (as configured)"; For = "libmpv" }
    @{ Name = "libplacebo";     Version = "7.360.1";   Git = "https://code.videolan.org/videolan/libplacebo.git";         Ref = "v7.360.1";    License = "LGPL-2.1-or-later"; For = "libmpv"; Submodules = $true }
    @{ Name = "libass";         Version = "0.17.4";    Git = "https://github.com/libass/libass.git";                       Ref = "0.17.4";      License = "ISC";                          For = "libmpv" }
    @{ Name = "harfbuzz";       Version = "14.1.0";    Git = "https://github.com/harfbuzz/harfbuzz.git";                   Ref = "14.1.0";      License = "MIT";                          For = "libmpv" }
    @{ Name = "fribidi";        Version = "1.0.16";    Git = "https://github.com/fribidi/fribidi.git";                     Ref = "v1.0.16";     License = "LGPL-2.1-or-later";            For = "libmpv" }
    @{ Name = "freetype";       Version = "2.14.3";    Git = "https://gitlab.freedesktop.org/freetype/freetype.git";       Ref = "VER-2-14-3";  License = "FTL OR GPL-2.0-or-later";      For = "libmpv" }
    @{ Name = "fontconfig";     Version = "2.17.1";    Git = "https://gitlab.freedesktop.org/fontconfig/fontconfig.git";   Ref = "2.17.1";      License = "HPND-sell-variant (MIT-style)"; For = "libmpv" }
    @{ Name = "libxml2";        Version = "2.15.2";    Git = "https://gitlab.gnome.org/GNOME/libxml2.git";                 Ref = "v2.15.2";     License = "MIT";                          For = "libmpv" }
    @{ Name = "mbedtls";        Version = "3.6.6";     Git = "https://github.com/Mbed-TLS/mbedtls.git";                    Ref = "v3.6.6";      License = "Apache-2.0 OR GPL-2.0-or-later"; For = "libmpv"; Submodules = $true }
    @{ Name = "dav1d";          Version = "1.5.3";     Git = "https://code.videolan.org/videolan/dav1d.git";               Ref = "1.5.3";       License = "BSD-2-Clause";                 For = "libmpv" }
    @{ Name = "lua";            Version = "5.2.4";     Url = "https://www.lua.org/ftp/lua-5.2.4.tar.gz";                                        License = "MIT";                          For = "libmpv" }
    @{ Name = "libunibreak";    Version = "6.1";       Url = "https://github.com/adah1972/libunibreak/releases/download/libunibreak_6_1/libunibreak-6.1.tar.gz"; License = "Zlib"; For = "libmpv" }

    # --- org.jellyfin.media3:media3-ffmpeg-decoder 1.8.0+1 (tag v1.8.0+1; build.sh + submodules) ---
    @{ Name = "jellyfin-androidx-media"; Version = "1.8.0+1"; Git = "https://github.com/jellyfin/jellyfin-androidx-media.git"; Ref = "84ef4b7201a9e1edfc699c31acbc505511a4af1f"; License = "GPL-3.0 (as published)"; For = "media3-ffmpeg-decoder" }
    @{ Name = "ffmpeg-jellyfin"; Version = "release-6.0-d388c34"; Git = "https://github.com/FFmpeg/FFmpeg.git"; Ref = "d388c347d41e4eb516dec05910551c5461e65615"; License = "LGPL-2.1-or-later (decoders as configured)"; For = "media3-ffmpeg-decoder" }
    @{ Name = "androidx-media"; Version = "1.8.0-b7bbc6e"; Git = "https://github.com/androidx/media.git"; Ref = "b7bbc6e2bc3e45ff3ed99884c114c50f03bba5c9"; License = "Apache-2.0 (decoder_ffmpeg JNI glue)"; For = "media3-ffmpeg-decoder" }
)

function Test-Sha([string]$ref) { $ref -match '^[0-9a-f]{40}$' }

# core.longpaths: mbedtls and others exceed Windows' 260-char path limit.
# Passed with -c so submodule clones (child processes) inherit it too.
function Invoke-Git { & git -c core.longpaths=true @args }

if ($Only) {
    # `-File` passes "a,b" as one string; split so both call styles work.
    $Only = $Only | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ }
    $Sources = $Sources | Where-Object { $Only -contains $_.Name }
    if (-not $Sources) { throw "No component matches -Only $($Only -join ',')" }
}

if ($Check) {
    $failed = 0
    foreach ($s in $Sources) {
        if ($s.Url) {
            try { Invoke-WebRequest $s.Url -Method Head -UseBasicParsing | Out-Null; $ok = $true } catch { $ok = $false }
            $what = "tarball"
        } elseif (Test-Sha $s.Ref) {
            # ls-remote can't see arbitrary commits; ask GitHub's API instead.
            $repo = $s.Git -replace '^https://github.com/', '' -replace '\.git$', ''
            try { Invoke-RestMethod "https://api.github.com/repos/$repo/commits/$($s.Ref)" -Headers @{ 'User-Agent' = 'megh-gpl-sources' } | Out-Null; $ok = $true } catch { $ok = $false }
            $what = "commit"
        } else {
            git ls-remote --exit-code --tags $s.Git "refs/tags/$($s.Ref)" *> $null
            $ok = $LASTEXITCODE -eq 0
            $what = "tag"
        }
        "{0,-4} {1,-24} {2,-8} {3}" -f ($(if ($ok) { "ok" } else { "MISS" })), $s.Name, $what, ($(if ($s.Url) { $s.Url } else { $s.Ref }))
        if (-not $ok) { $failed++ }
    }
    if ($failed) { throw "$failed source(s) not found upstream" }
    return
}

New-Item -ItemType Directory -Force $OutDir | Out-Null
$OutDir = (Resolve-Path $OutDir).Path
$work = Join-Path $OutDir "_work"
New-Item -ItemType Directory -Force $work | Out-Null

foreach ($s in $Sources) {
    $archive = Join-Path $OutDir "$($s.Name)-$($s.Version).tar.gz"
    if (Test-Path $archive) { "skip  $($s.Name) (exists)"; continue }
    "fetch $($s.Name) $($s.Version)"
    if ($s.Url) {
        Invoke-WebRequest $s.Url -OutFile $archive -UseBasicParsing
        continue
    }
    $dir = Join-Path $work "$($s.Name)-$($s.Version)"
    if (Test-Path $dir) { Remove-Item $dir -Recurse -Force }
    Invoke-Git init -q $dir
    Invoke-Git -C $dir remote add origin $s.Git
    Invoke-Git -C $dir fetch -q --depth 1 origin $s.Ref
    if ($LASTEXITCODE -ne 0) { throw "git fetch failed for $($s.Name) @ $($s.Ref)" }
    Invoke-Git -C $dir -c advice.detachedHead=false checkout -q FETCH_HEAD
    if ($LASTEXITCODE -ne 0) { throw "checkout failed for $($s.Name)" }
    if ($s.Submodules) {
        Invoke-Git -C $dir submodule update -q --init --recursive --depth 1
        if ($LASTEXITCODE -ne 0) { throw "submodules failed for $($s.Name)" }
    }
    tar -czf $archive --exclude=.git -C $work "$($s.Name)-$($s.Version)"
    if ($LASTEXITCODE -ne 0) { throw "tar failed for $($s.Name)" }
    Remove-Item $dir -Recurse -Force
}
Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue

# Checksums and an index for whoever downloads the release.
$archives = Get-ChildItem $OutDir -Filter *.tar.gz | Sort-Object Name
$archives | ForEach-Object { "{0}  {1}" -f (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower(), $_.Name } |
    Set-Content (Join-Path $OutDir "SHA256SUMS") -Encoding ascii

$index = @(
    "# Megh: GPL Corresponding Source",
    "",
    "Sources of the native libraries bundled in the Megh TV app, at the exact",
    "revisions they were built from. Build scripts: libmpv-android (buildscripts/)",
    "and jellyfin-androidx-media (build.sh). Megh's own source is the Git tag of",
    "this release.",
    "",
    "| Archive | Upstream | Revision | License | Bundled via |",
    "|---|---|---|---|---|"
)
foreach ($s in $Sources) {
    $upstream = if ($s.Url) { $s.Url } else { $s.Git }
    $rev = if ($s.Url) { $s.Version } else { $s.Ref }
    $index += "| $($s.Name)-$($s.Version).tar.gz | $upstream | $rev | $($s.License) | $($s.For) |"
}
$index | Set-Content (Join-Path $OutDir "SOURCES.md") -Encoding utf8
"done: $($archives.Count) archives in $OutDir"
