package ru.itmo.nemat.weezzy.recommendation

fun recommendationJson(id: String, name: String = "Person $id", skills: List<String> = emptyList()) =
    """{"profile":{"id":"$id","displayName":"$name","bio":"bio","faculty":"ФИТиП",""" +
        """"course":2,"status":"ACTIVE","deleted":false,"userId":"u-$id","photos":[""" +
        """{"id":"ph-$id","downloadUrl":"http://storage.test/$id.jpg","contentType":"image/jpeg",""" +
        """"sizeBytes":10,"position":0,"avatar":true}]},"score":5,""" +
        """"matchedSkills":[${skills.joinToString(",") { "\"$it\"" }}],"matchedInterests":[],""" +
        """"matchedGoals":["Найти команду"],""" +
        """"reason":{"scoreBreakdown":{"skills":3,"interests":0,"goals":2},""" +
        """"matchedCounts":{"skills":1,"interests":0,"goals":1}}}"""

fun sessionItemJson(id: String, myVote: String? = null, matched: Boolean = false) =
    recommendationJson(id).dropLast(1) +
        ""","entryId":"e-$id","myVote":${myVote?.let { "\"$it\"" } ?: "null"},"matched":$matched}"""

fun sessionPageJson(
    items: List<String>,
    sessionId: String = "s1",
    pageCursor: String = "c0",
    nextCursor: String? = null,
    previousCursor: String? = null,
    snapshotLimited: Boolean = false,
) =
    """{"sessionId":"$sessionId","createdAt":"2026-12-17T12:00:00",""" +
        """"expiresAt":"2026-12-18T12:00:00","pageSize":10,"entryCount":${items.size},""" +
        """"snapshotLimited":$snapshotLimited,"items":[${items.joinToString(",")}],""" +
        """"pageCursor":"$pageCursor",""" +
        """"nextCursor":${nextCursor?.let { "\"$it\"" } ?: "null"},""" +
        """"previousCursor":${previousCursor?.let { "\"$it\"" } ?: "null"}}"""

fun voteJson(target: String, action: String = "LIKE", matched: Boolean = false) =
    """{"sourceProfileId":"me","targetProfileId":"$target","action":"$action",""" +
        """"createdAt":"2026-12-06T12:00:00","updatedAt":"2026-12-06T12:00:00",""" +
        """"targetDeleted":false,"matched":$matched}"""

fun profileJson(
    id: String,
    name: String = "Person $id",
    telegram: String? = null,
    deleted: Boolean = false,
    myVote: String? = null,
) =
    """{"id":"$id","displayName":"$name","bio":"bio","faculty":"ФИТиП","course":2,""" +
        """"status":"${if (deleted) "DELETED" else "ACTIVE"}","deleted":$deleted,""" +
        (telegram?.let { """"telegram":"$it",""" } ?: "") +
        (myVote?.let { """"myVote":"$it",""" } ?: "") +
        """"photos":[]}"""

fun matchPage(ids: List<String>, nextCursor: String? = null) =
    """{"content":[${ids.joinToString(",") {
        """{"matchedProfile":${profileJson(it, telegram = "tg_$it")},"createdAt":"2026-12-06T12:00:00"}"""
    }}],"nextCursor":${nextCursor?.let { "\"$it\"" } ?: "null"}}"""
