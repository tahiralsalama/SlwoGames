package com.slwogames.mobile.data

data class GameProfile(
    val id: String,
    val title: String,
    val genreAr: String,
    val mainRoiTop: Float = 0.72f,
    val mainRoiBottom: Float = 0.96f,
    val secondaryRoiTop: Float = 0.04f,
    val secondaryRoiBottom: Float = 0.25f
)

object GameCatalog {
    val games: List<GameProfile> = listOf(
        GameProfile("gta6", "Grand Theft Auto VI", "عالم مفتوح / قصة", 0.75f, 0.96f, 0.04f, 0.28f),
        GameProfile("rdr2", "Red Dead Redemption 2", "أكشن / مغامرات", 0.74f, 0.96f, 0.04f, 0.24f),
        GameProfile("gowr", "God of War Ragnarök", "أكشن / أساطير", 0.73f, 0.95f, 0.05f, 0.24f),
        GameProfile("tlou2", "The Last of Us Part II", "دراما / بقاء", 0.74f, 0.96f, 0.04f, 0.22f),
        GameProfile("elden", "Elden Ring", "أكشن RPG", 0.73f, 0.96f, 0.05f, 0.25f),
        GameProfile("cp2077", "Cyberpunk 2077", "خيال علمي RPG", 0.74f, 0.96f, 0.05f, 0.28f),
        GameProfile("got", "Ghost of Tsushima", "ساموراي / قصة", 0.74f, 0.96f, 0.05f, 0.24f),
        GameProfile("spiderman2", "Marvel's Spider-Man 2", "أكشن / بطل خارق", 0.74f, 0.96f, 0.04f, 0.24f),
        GameProfile("generic", "أي لعبة أخرى (وضع ذكي عام)", "تلقائي لجميع الألعاب", 0.70f, 0.97f, 0.04f, 0.26f)
    )

    fun byId(id: String): GameProfile = games.firstOrNull { it.id == id } ?: games.last()
}
