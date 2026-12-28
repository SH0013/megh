# Rebuild the two ARM libraries in tv/src/main/jniLibs. Requires JDK 17, Git, tar and the Android SDK.
param([string]$Sdk = "$env:LOCALAPPDATA/Android/Sdk")
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot
$work = Join-Path $env:TEMP ("megh-av1-" + [guid]::NewGuid().ToString("N").Substring(0,8))
$ndk = "$Sdk/ndk/27.2.12479018"
$cm = "$Sdk/cmake/3.22.1/bin"
if (!(Test-Path "$ndk/build/cmake/android.toolchain.cmake") -or !(Test-Path "$cm/cmake.exe")) {
    throw "Install NDK 27.2.12479018 and CMake 3.22.1 with Android SDK Manager."
}
New-Item -ItemType Directory $work | Out-Null
Write-Output "Build sources and logs in $work"
function Expand-MeghDependency([string]$name, [string]$url, [int]$strip, [string]$hash) {
    $archive = "$work/$name.tar.gz"
    curl.exe --retry 2 -fsSL $url -o $archive
    if ($LASTEXITCODE -or (Get-FileHash $archive).Hash -ne $hash) { throw "Failed source check for $name" }
    New-Item -ItemType Directory "$work/$name" | Out-Null
    $paths = @()
    if ($name -eq "media") { $paths = @("media-1.8.0/libraries/decoder_av1") }
    tar.exe -xzf $archive -C "$work/$name" "--strip-components=$strip" @paths
    if ($LASTEXITCODE) { throw "Failed extraction for $name" }
}
Expand-MeghDependency media https://codeload.github.com/androidx/media/tar.gz/refs/tags/1.8.0 3 262C96A9350DF79F491A00162C9BD112FC4C97055CA5CD20FDA1F9D758D5A393
Expand-MeghDependency cpu_features https://codeload.github.com/google/cpu_features/tar.gz/refs/tags/v0.9.0 1 BDB3484DE8297C49B59955C3B22DBA834401BC2DF984EF5CFC17ACBE69C5018E
Expand-MeghDependency libgav1 https://chromium.googlesource.com/codecs/libgav1/+archive/refs/tags/v0.19.0.tar.gz 0 C707D2DC67750F5FE66706520E164703E4680D8733A6E8C24DAB612BB4C10281
Expand-MeghDependency absl https://codeload.github.com/abseil/abseil-cpp/tar.gz/refs/tags/20240116.2 1 733726B8C3A6D39A4120D7E45EA8B41A434CDACDE401CBA500F14236C49B39DC
$jni = "$work/media/src/main/jni"
foreach ($source in "cpu_features","libgav1") {
    New-Item -ItemType Junction -Path "$jni/$source" -Target "$work/$source" | Out-Null
}
New-Item -ItemType Junction -Path "$work/libgav1/third_party/abseil-cpp" -Target "$work/absl" | Out-Null
foreach ($abi in "armeabi-v7a","arm64-v8a") {
    & "$cm/cmake.exe" -G Ninja -S $jni -B "$work/$abi" "-DCMAKE_MAKE_PROGRAM=$cm/ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DANDROID_ABI=$abi" -DANDROID_PLATFORM=android-23 -DCMAKE_BUILD_TYPE=Release -DLIBGAV1_ENABLE_TESTS=OFF -DLIBGAV1_ENABLE_EXAMPLES=OFF -DBUILD_TESTING=OFF -DABSL_PROPAGATE_CXX_STD=ON
    if ($LASTEXITCODE) { throw "AV1 configure failed" }
    & "$cm/cmake.exe" --build "$work/$abi" --target gav1JNI -j 5
    if ($LASTEXITCODE) { throw "AV1 compilation failed" }
    & "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded "$work/$abi/libgav1JNI.so" -o "$root/tv/src/main/jniLibs/$abi/libgav1JNI.so"
    if ($LASTEXITCODE) { throw "Stripping $abi failed" }
}
