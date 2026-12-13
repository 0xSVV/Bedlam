package ru.shapovalov.bedlam.core.profile.data.mapper

import ru.shapovalov.bedlam.core.profile.data.local.ProfileEntity
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.hysteria.api.serverDisplayAddress

fun ProfileEntity.toDomain(): Profile = Profile(
    id = id,
    name = if (
        name.startsWith("realm://", ignoreCase = true) ||
        name.startsWith("realm+http://", ignoreCase = true)
    ) {
        serverDisplayAddress(name)
    } else {
        name
    },
    config = config,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Profile.toEntity(): ProfileEntity = ProfileEntity(
    id = id,
    name = name,
    config = config,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
