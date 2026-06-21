package space.harbour.cloud.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data JPA Repository for managing BulkRequest entities.
 */
@Repository
public interface BulkRequestRepository extends JpaRepository<BulkRequest, Long> {
	@EntityGraph(attributePaths = "items")
	Optional<BulkRequest> findWithItemsById(Long id);
}
