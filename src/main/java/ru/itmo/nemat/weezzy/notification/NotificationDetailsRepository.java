package ru.itmo.nemat.weezzy.notification;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface NotificationDetailsRepository extends Repository<Notification, UUID> {
	@Query("""
			SELECT application.id AS sourceId, application.applicantProfile.id AS profileId
			FROM TeamApplication application
			WHERE application.id IN :ids
			""")
	List<ProfileReference> findApplicants(@Param("ids") Collection<UUID> ids);

	@Query("""
			SELECT invitation.id AS sourceId, invitation.inviteeProfile.id AS profileId
			FROM TeamInvitation invitation
			WHERE invitation.id IN :ids
			""")
	List<ProfileReference> findInvitees(@Param("ids") Collection<UUID> ids);

	@Query("""
			SELECT position.id AS positionId, position.name AS positionName,
				team.id AS teamId, team.name AS teamName
			FROM TeamPosition position
			JOIN position.team team
			WHERE position.id IN :ids
			""")
	List<TeamPositionView> findTeamPositions(@Param("ids") Collection<UUID> ids);

	@Query("""
			SELECT location.id AS sourceId, location.id AS locationId, location.name AS name
			FROM Location location
			WHERE location.id IN :ids
			""")
	List<LocationView> findLocations(@Param("ids") Collection<UUID> ids);

	@Query("""
			SELECT request.id AS sourceId, location.id AS locationId, location.name AS name
			FROM LunchRequest request
			JOIN request.location location
			WHERE request.id IN :ids
			""")
	List<LocationView> findLunchRequestLocations(@Param("ids") Collection<UUID> ids);

	interface ProfileReference {
		UUID getSourceId();

		UUID getProfileId();
	}

	interface TeamPositionView {
		UUID getPositionId();

		String getPositionName();

		UUID getTeamId();

		String getTeamName();
	}

	interface LocationView {
		UUID getSourceId();

		UUID getLocationId();

		String getName();
	}
}
