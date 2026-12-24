# Dot-source this file: . .\scripts\env.ps1
$Root = "$env:USERPROFILE\android-toolchain"
$env:JAVA_HOME = "$Root\jdk17"
$env:ANDROID_HOME = "$Root\sdk"
$env:GRADLE_USER_HOME = "$env:USERPROFILE\.gradle"
$env:Path = "$env:JAVA_HOME\bin;$Root\sdk\cmdline-tools\latest\bin;$Root\sdk\platform-tools;$Root\gradle-8.10.2\bin;$env:Path"
