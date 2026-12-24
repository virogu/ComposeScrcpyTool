/*
 * Copyright 2022-2026 Virogu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

import bean.AppBuildInfo
import org.gradle.api.tasks.bundling.Zip
import org.gradle.kotlin.dsl.extra
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.support.uppercaseFirstChar
import java.io.File
import java.text.DecimalFormat

plugins {
    id("config.git.version")
}

val appBuildInfo = extra["appBuildInfo"] as AppBuildInfo

val outputDirFile: File = project.rootDir.resolve("out/main-release")
val targetPlatforms: List<String> = listOf("msi", "deb", "dmg")
val installName: String = appBuildInfo.installProgramName
val msiVersion: String = appBuildInfo.msiPackageVersion
val commitShortId: String = appBuildInfo.gitCommitShortId

val packZip = tasks.register("packZip") {
    description = "packZip"
    group = "package"
    dependsOn("createReleaseDistributable", "zipDistributable")
}

val pack = tasks.register("pack") {
    description = "packAll"
    group = "package"
    dependsOn("packageReleaseDistributionForCurrentOS", packZip)
    val dir = outputDirFile
    val platforms = targetPlatforms
    val baseName = installName
    val version = msiVersion
    val commitId = commitShortId
    doLast {
        val taskLogger = this.logger
        platforms.forEach { ext ->
            taskLogger.lifecycle("rename $ext package")
            dir.resolve(ext).listFiles()?.filter { f ->
                f.isFile && f.name.endsWith(".$ext")
            }?.forEach { f ->
                val newName = "$baseName-${version}_$commitId.${f.extension}"
                taskLogger.lifecycle("rename [${f.name}] to [$newName]")
                f.renameTo(File(f.parentFile, newName))
            }
        }
    }
}

val cleanPackDir = tasks.register("cleanPackDir") {
    description = "cleanPackDir"
    group = "package"
    val dir = outputDirFile
    doLast {
        dir.deleteRecursively()
    }
}

val zipDistributable = tasks.register<Zip>("zipDistributable") {
    description = "zipDistributable"
    group = "package"
    mustRunAfter("createReleaseDistributable")
    val path = outputDirFile.resolve("app/$installName")
    from(path.path)
    archiveBaseName.set(installName)
    archiveVersion.set("${msiVersion}_$commitShortId")
    archiveExtension.set("zip")
    destinationDirectory.set(outputDirFile.resolve("zip"))
    val archiveFileProvider = archiveFile
    doLast {
        val zipFile = archiveFileProvider.get().asFile
        val size = DecimalFormat(".##").format(zipFile.length() / (1024 * 1024f))
        this.logger.lifecycle("zip file [${zipFile.path}] success, size: ${size}MB")
    }
}

targetPlatforms.forEach { packName ->
    val packNameCap = packName.uppercaseFirstChar()
    tasks.register("pack${packNameCap}") {
        description = "pack${packNameCap}"
        group = "package"
        dependsOn("packageRelease$packNameCap")
        val dir = outputDirFile
        val baseName = installName
        val version = msiVersion
        val commitId = commitShortId
        val ext = packName
        doLast {
            val taskLogger = this.logger
            taskLogger.lifecycle("rename $ext package")
            dir.resolve(ext).listFiles()?.filter { f ->
                f.isFile && f.name.endsWith(".$ext")
            }?.forEach { f ->
                val newName = "$baseName-${version}_$commitId.${f.extension}"
                taskLogger.lifecycle("rename [${f.name}] to [$newName]")
                f.renameTo(File(f.parentFile, newName))
            }
        }
    }
}
