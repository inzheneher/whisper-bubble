package com.whisperbubble.testutil

import java.io.File

/** Locates files in the repo-level `shared/` folder from the Gradle test working directory. */
object SharedSpecs {
    fun file(name: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "shared/$name")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        error("shared/$name not found above ${File("").absolutePath}")
    }
}
