package org.openreferee.venue;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, Long> {

    List<RoleAssignment> findByUserId(long userId);

    List<RoleAssignment> findByUserIdIn(Collection<Long> userIds);

    List<RoleAssignment> findByVenueIdAndRole(long venueId, VenueRole role);

    List<RoleAssignment> findByVenueIdOrderByRoleAscGrantedAtAsc(long venueId);

    boolean existsByUserIdAndVenueIdAndRoleIn(long userId, long venueId, Collection<VenueRole> roles);

    boolean existsByUserIdAndVenueIdAndRole(long userId, long venueId, VenueRole role);
}
