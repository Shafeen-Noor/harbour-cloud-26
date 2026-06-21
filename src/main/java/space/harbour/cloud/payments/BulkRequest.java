package space.harbour.cloud.payments;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * JPA Entity representing a bulk payment propagation request.
 */
@Entity
@Table(name = "bulk_requests")
public class BulkRequest {

	@Id
	@GeneratedValue(strategy = GenerationType.AUTO)
	private Long id;

	private String status; // PENDING, PROCESSING, DONE
	private int totalRecords;
	private int successfulRecords;
	private int failedRecords;

	private Instant createdAt;
	private Instant updatedAt;

	@OneToMany(cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	@JoinColumn(name = "bulk_request_id")
	private List<BulkPaymentItem> items = new ArrayList<>();

	public BulkRequest() {
	}

	@PrePersist
	protected void onCreate() {
		createdAt = Instant.now();
		updatedAt = Instant.now();
	}

	@PreUpdate
	protected void onUpdate() {
		updatedAt = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public int getTotalRecords() {
		return totalRecords;
	}

	public void setTotalRecords(int totalRecords) {
		this.totalRecords = totalRecords;
	}

	public int getSuccessfulRecords() {
		return successfulRecords;
	}

	public void setSuccessfulRecords(int successfulRecords) {
		this.successfulRecords = successfulRecords;
	}

	public int getFailedRecords() {
		return failedRecords;
	}

	public void setFailedRecords(int failedRecords) {
		this.failedRecords = failedRecords;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}

	public List<BulkPaymentItem> getItems() {
		return items;
	}

	public void setItems(List<BulkPaymentItem> items) {
		this.items = items;
	}
}
