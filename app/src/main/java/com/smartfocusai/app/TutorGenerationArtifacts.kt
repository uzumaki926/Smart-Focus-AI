package com.smartfocusai.app

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Files made by one generation. Never inspect or delete files made by another chat. */
internal class TutorGenerationArtifacts {
    private val paths: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun track(path: String) {
        if (path.isNotBlank()) paths.add(path)
    }

    fun trackAll(newPaths: Iterable<String>) = newPaths.forEach(::track)

    /** Caller supplies a snapshot of paths still referenced by saved chats. */
    fun deleteUnreferenced(referencedPaths: Set<String>) {
        paths.forEach { path ->
            if (path !in referencedPaths) runCatching { File(path).delete() }
        }
        paths.clear()
    }
}
