package ru.itmo.nemat.weezzy.team

fun teamOptionJson(
    id: String,
    matched: List<String> = emptyList(),
    unmatched: List<String> = emptyList(),
) =
    """{"request":{"id":"r-$id","title":"Request $id","description":null,""" +
        """"recruitmentDeadline":"2027-01-10T18:00:00"},""" +
        """"position":{"id":"rp-$id","teamPositionId":"tp-$id","name":"Position $id",""" +
        """"description":null,"capacity":2,"filledSlotsCount":1,"remainingSlotsCount":1,""" +
        """"skills":[${(matched + unmatched).joinToString(",") { skillJson(it) }}]},""" +
        """"matchedSkillIds":${idsJson(matched)},"unmatchedSkillIds":${idsJson(unmatched)}}"""

fun teamCardJson(
    id: String,
    options: List<String> = listOf(teamOptionJson(id)),
    recommended: String = id,
) =
    """{"entryId":"e-$id","team":{"id":"$id","name":"Team $id","purpose":"Purpose $id",""" +
        """"description":null,"ownerProfileId":"p-$id","members":[{"profileId":"p-$id",""" +
        """"displayName":"Owner $id","username":"owner_$id","positionId":"tp-owner-$id",""" +
        """"positionName":"Designer","joinedAt":"2026-12-20T12:00:00","photos":[""" +
        """{"id":"ph-$id","downloadUrl":"http://storage.test/$id.jpg",""" +
        """"downloadUrlExpiresAt":"2026-12-25T13:00:00","contentType":"image/jpeg",""" +
        """"sizeBytes":10,"position":0,"avatar":true}]}]},""" +
        """"recommendedTeamPositionId":"tp-$recommended","options":[${options.joinToString(",")}]}"""

fun teamPageJson(
    items: List<String>,
    sessionId: String = "s1",
    pageCursor: String = "c0",
    nextCursor: String? = null,
    previousCursor: String? = null,
) =
    """{"sessionId":"$sessionId","createdAt":"2026-12-25T12:00:00",""" +
        """"expiresAt":"2026-12-26T12:00:00","pageSize":10,"items":[${items.joinToString(",")}],""" +
        """"pageCursor":"$pageCursor","nextCursor":${stringJson(nextCursor)},""" +
        """"previousCursor":${stringJson(previousCursor)}}"""

fun teamApplicationJson(
    id: String,
    status: String = "PENDING",
    message: String? = null,
    resolvedAt: String? = null,
    positionId: String = "rp1",
) =
    """{"id":"$id","teamId":"t1","teamName":"Team $id","requestId":"r1",""" +
        """"positionId":"$positionId","teamPositionId":"tp1","positionName":"Position $id",""" +
        """"applicantProfileId":"me","message":${stringJson(message)},"status":"$status",""" +
        """"createdAt":"2026-12-25T12:00:00","resolvedAt":${stringJson(resolvedAt)}}"""

fun teamApplicationPageJson(items: List<String>, page: Int = 0, hasNext: Boolean = false) =
    """{"content":[${items.joinToString(",")}],"page":$page,"size":20,""" +
        """"totalElements":${items.size},"totalPages":1,"hasNext":$hasNext,"hasPrevious":${page > 0}}"""

fun teamMembershipJson(
    id: String,
    status: String = "ACTIVE",
    owner: Boolean = false,
    members: Int = 3,
    slots: Int = 2,
) =
    """{"teamId":"$id","name":"Team $id","purpose":"Purpose $id","status":"$status",""" +
        """"ownerProfileId":"${if (owner) "me" else "p-$id"}","owner":$owner,""" +
        """"positionId":"tp-$id","positionName":"Developer","memberCount":$members,""" +
        """"remainingSlotsCount":$slots,"joinedAt":"2026-12-20T12:00:00",""" +
        """"updatedAt":"2026-12-20T12:00:00"}"""

fun teamJson(id: String) =
    """{"id":"$id","name":"Team $id","purpose":"Purpose $id","description":"About $id",""" +
        """"ownerProfileId":"p-$id","status":"ACTIVE","members":[""" +
        """{"profileId":"p-$id","displayName":"Owner $id","username":"owner_$id",""" +
        """"positionId":"tp-owner-$id","positionName":"Designer",""" +
        """"joinedAt":"2026-12-19T12:00:00","photos":[]},""" +
        """{"profileId":"me","displayName":"Me","username":"me","positionId":"tp-$id",""" +
        """"positionName":"Developer","joinedAt":"2026-12-20T12:00:00","photos":[]}],""" +
        """"positions":[{"id":"tp-$id","name":"Developer","description":null,"capacity":2,""" +
        """"filledSlotsCount":1,"remainingSlotsCount":1,"skills":[${skillJson("k1")}]}],""" +
        """"createdAt":"2026-12-19T12:00:00","updatedAt":"2026-12-20T12:00:00"}"""

private fun skillJson(id: String) =
    """{"id":"$id","name":"Skill $id","description":null,"createdAt":"2026-01-01T00:00:00"}"""

private fun idsJson(ids: List<String>) = ids.joinToString(",", "[", "]") { "\"$it\"" }

private fun stringJson(value: String?) = value?.let { "\"$it\"" } ?: "null"
