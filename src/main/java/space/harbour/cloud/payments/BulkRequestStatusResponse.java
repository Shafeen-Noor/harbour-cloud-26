package space.harbour.cloud.payments;

import java.util.List;

/**
 * DTO representing the response shape of a bulk request's execution status.
 */
public record BulkRequestStatusResponse(
		Long requestId,
		String status,
		int totalRecords,
		int successfulRecords,
		int failedRecords,
		List<FailedRecordDetail> failures
) {
	/**
	 * Detailed context of a single payment record failure during propagation.
	 */
	public record FailedRecordDetail(
			int lineNumber,
			String idempotencyKey,
			String error
	) {}
}
