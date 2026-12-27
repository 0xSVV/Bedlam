package ru.shapovalov.bedlam.core.profile.data.mapper

import ru.shapovalov.bedlam.core.profile.data.local.ProfileEntity
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.model.profileDisplayName

fun ProfileEntity.toDomain(): Profile = Profile(
    id = id,
    name = profileDisplayName(name),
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
