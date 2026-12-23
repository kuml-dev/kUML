package dev.kuml.mcp.uibench

import kotlinx.serialization.json.Json

/** The 20 German interface descriptions of the UI authoring benchmark (`/ui-bench/corpus.json`). */
internal object UiBenchCorpus {
    internal const val TASK_COUNT: Int = 20
    internal const val MAX_DESCRIPTION_CHARS: Int = 400

    private val json = Json { ignoreUnknownKeys = false }

    internal fun load(): List<UiBenchTask> {
        val stream = javaClass.getResourceAsStream("/ui-bench/corpus.json") ?: error("Missing resource /ui-bench/corpus.json")
        val file = json.decodeFromString(UiBenchCorpusFile.serializer(), stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        validate(file.tasks)
        return file.tasks
    }

    internal fun validate(tasks: List<UiBenchTask>) {
        require(tasks.size == TASK_COUNT) { "The corpus must hold exactly $TASK_COUNT tasks, found ${tasks.size}" }
        require(tasks.map { it.id }.toSet().size == tasks.size) { "Task ids must be unique" }
        tasks.forEach {
            require(it.descriptionDe.isNotBlank()) { "Task ${it.id} has no description" }
            require(it.descriptionDe.length <= MAX_DESCRIPTION_CHARS) { "Task ${it.id} description is longer than $MAX_DESCRIPTION_CHARS" }
        }
    }
}
