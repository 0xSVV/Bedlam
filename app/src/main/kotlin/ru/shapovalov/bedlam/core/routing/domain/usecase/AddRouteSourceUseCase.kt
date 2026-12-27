package ru.shapovalov.bedlam.core.routing.domain.usecase

import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.routing.domain.model.DirectRouteSource
import ru.shapovalov.bedlam.core.routing.domain.repository.DirectRouteResolver
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository

@Inject
class AddRouteSourceUseCase(
    private val repo: RoutingRepository,
    private val resolver: DirectRouteResolver,
) {
    suspend operator fun invoke(source: DirectRouteSource): Boolean = addAll(listOf(source)) > 0

    internal suspend fun addAll(sources: List<DirectRouteSource>): Int {
        // Persist the whole preset before a cancellable DNS or ASN lookup starts.
        val added = repo.insertMissingSources(sources)
        for (source in added) {
            val result = resolver.resolve(source)
            result.onSuccess { repo.recordResolution(source, it, error = null) }
            result.onFailure { repo.recordResolutionError(source, it.message) }
        }
        return added.size
    }
}
