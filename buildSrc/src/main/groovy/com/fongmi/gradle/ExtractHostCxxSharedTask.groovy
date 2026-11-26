package com.fongmi.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

import java.util.zip.ZipFile

/**
 * G7-B 修法 A1（宿主重新携带 libc++_shared.so）：
 * 从 P1-A 甲胖 AAR（app/libs/lib-mpvplayer-release.aar）按 ABI 取出
 * jni/&lt;abi&gt;/libc++_shared.so，写到 variant 专属生成目录的 lib/&lt;abi&gt;/ 下，
 * 由 variant.sources.jniLibs.addGeneratedSourceDirectory 供宿主打包。
 * 只取 libc++_shared.so；libmpv.so／libplayer.so 仍由 AbiApkPackaging :47
 * 的排除表挡在宿主 lib/ 之外，本任务不碰它们。
 */
abstract class ExtractHostCxxSharedTask extends DefaultTask {

    static final String LIBRARY = 'libc++_shared.so'

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    abstract RegularFileProperty getMpvArchive()

    @Input
    abstract ListProperty<String> getAbis()

    @OutputDirectory
    abstract DirectoryProperty getOutputDirectory()

    @Internal
    abstract DirectoryProperty getJniDirectory()

    ExtractHostCxxSharedTask() {
        jniDirectory.set(outputDirectory.dir('lib'))
    }

    @TaskAction
    void extractHostCxxShared() {
        def output = outputDirectory.get().asFile
        if (output.exists() && !output.deleteDir()) throw new GradleException("Cannot clean ${output}")
        def archive = mpvArchive.get().asFile
        new ZipFile(archive).withCloseable { source ->
            for (def abi : abis.get()) {
                def entry = source.getEntry("jni/${abi}/${LIBRARY}".toString())
                if (entry == null) throw new GradleException("Missing jni/${abi}/${LIBRARY} in ${archive}")
                def target = new File(jniDirectory.get().asFile, "${abi}/${LIBRARY}".toString())
                target.parentFile.mkdirs()
                source.getInputStream(entry).withCloseable { input ->
                    target.newOutputStream().withCloseable { stream -> stream << input }
                }
                if (target.length() != entry.size || target.length() <= 0) throw new GradleException("Invalid ${target} (expected ${entry.size} bytes)")
                logger.lifecycle("Host ${LIBRARY} for ${abi}: ${target.length()} bytes from ${archive.name}")
            }
        }
    }
}
