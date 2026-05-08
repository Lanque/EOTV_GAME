param(
    [string]$OutputDir = "build/submission",
    [string]$ZipName = "build/EchoesOfTheVoid_submission.zip"
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$stagingDir = Join-Path $root $OutputDir
$zipPath = Join-Path $root $ZipName

function Copy-IfExists {
    param(
        [string]$Source,
        [string]$Destination
    )

    if (Test-Path $Source) {
        $sourceItem = Get-Item $Source

        if ($sourceItem.PSIsContainer) {
            if (-not (Test-Path $Destination)) {
                New-Item -ItemType Directory -Path $Destination -Force | Out-Null
            }

            Copy-Item (Join-Path $Source "*") -Destination $Destination -Recurse -Force
        }
        else {
            Copy-Item $Source -Destination $Destination -Force
        }
    }
    else {
        throw "Required path is missing: $Source"
    }
}

Push-Location $root
try {
    Write-Host "Building client and server distributions..."
    & ".\gradlew.bat" "--rerun-tasks" "clean" "lwjgl3:distZip" "server:distZip"
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed."
    }

    if (Test-Path $stagingDir) {
        Remove-Item $stagingDir -Recurse -Force
    }

    if (Test-Path $zipPath) {
        Remove-Item $zipPath -Force
    }

    New-Item -ItemType Directory -Path $stagingDir | Out-Null

    $pathsToCopy = @(
        "assets",
        "core",
        "shared",
        "server\src",
        "lwjgl3\src",
        "gradle",
        "build.gradle",
        "settings.gradle",
        "gradlew",
        "gradlew.bat",
        "README.md",
        "MOODLE_DOKUMENTATSIOON.md",
        "lwjgl3\build\distributions\lwjgl3-1.0.0.zip",
        "server\build\distributions\server-1.0.0.zip"
    )

    Write-Host "Collecting submission files..."
    foreach ($relativePath in $pathsToCopy) {
        $source = Join-Path $root $relativePath
        $destination = Join-Path $stagingDir $relativePath
        $destinationParent = Split-Path -Parent $destination

        if ($destinationParent -and -not (Test-Path $destinationParent)) {
            New-Item -ItemType Directory -Path $destinationParent -Force | Out-Null
        }

        Copy-IfExists -Source $source -Destination $destination
    }

    Write-Host "Creating zip archive..."
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::CreateFromDirectory($stagingDir, $zipPath)

    Write-Host ""
    Write-Host "Done."
    Write-Host "Folder: $stagingDir"
    Write-Host "Zip:    $zipPath"
}
finally {
    Pop-Location
}
