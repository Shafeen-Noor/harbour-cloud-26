package space.harbour.cloud.payments;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Service to parse payment details from CSV and reliably propagate them asynchronously.
 */
@Service
public class PaymentPropagationService {

	private static final Logger log = LoggerFactory.getLogger(PaymentPropagationService.class);

	private final RestClient.Builder restClientBuilder;
	private final String externalUrl;
	private final BulkRequestRepository bulkRequestRepository;
	private final Executor taskExecutor;

	public PaymentPropagationService(RestClient.Builder restClientBuilder,
									 @Value("${payments.external-system.url}") String externalUrl,
									 BulkRequestRepository bulkRequestRepository,
									 @Qualifier("taskExecutor") Executor taskExecutor) {
		this.restClientBuilder = restClientBuilder;
		this.externalUrl = externalUrl;
		this.bulkRequestRepository = bulkRequestRepository;
		this.taskExecutor = taskExecutor;
	}

	/**
	 * Submits a bulk CSV request for background propagation.
	 */
	@Transactional
	public BulkRequestStatusResponse submitBulkRequest(InputStream csvInputStream) throws IOException {
		List<CsvPaymentParser.CsvRecord> records = CsvPaymentParser.parse(csvInputStream);

		BulkRequest bulkRequest = new BulkRequest();
		bulkRequest.setStatus("PENDING");
		bulkRequest.setTotalRecords(records.size());

		List<BulkPaymentItem> items = new ArrayList<>();
		for (CsvPaymentParser.CsvRecord record : records) {
			BigDecimal price = null;
			String priceParseError = null;
			String priceStr = record.get("price");
			if (priceStr != null && !priceStr.isBlank()) {
				try {
					price = new BigDecimal(priceStr);
				} catch (NumberFormatException e) {
					priceParseError = "price must be a valid number: " + priceStr;
				}
			}

			BulkPaymentItem item = new BulkPaymentItem(
					record.lineNumber(),
					record.get("storeId"),
					record.get("idempotencyKey"),
					record.get("coffeeType"),
					price,
					record.get("currency"),
					record.get("loyaltyCardId")
			);
			item.setValidationError(priceParseError);
			items.add(item);
		}

		bulkRequest.setItems(items);
		bulkRequest = bulkRequestRepository.save(bulkRequest);

		Long requestId = bulkRequest.getId();
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				taskExecutor.execute(() -> processBulkRequestAsync(requestId));
			}
		});

		return new BulkRequestStatusResponse(
				requestId,
				bulkRequest.getStatus(),
				bulkRequest.getTotalRecords(),
				bulkRequest.getSuccessfulRecords(),
				bulkRequest.getFailedRecords(),
				List.of()
		);
	}

	/**
	 * Asynchronously processes the payments inside the bulk request.
	 */
	public void processBulkRequestAsync(Long requestId) {
		BulkRequest bulkRequest = bulkRequestRepository.findWithItemsById(requestId).orElse(null);
		if (bulkRequest == null) {
			log.error("Bulk request not found for ID: {}", requestId);
			return;
		}

		bulkRequest.setStatus("PROCESSING");
		bulkRequestRepository.saveAndFlush(bulkRequest);

		RestClient restClient = this.restClientBuilder.build();

		for (BulkPaymentItem item : bulkRequest.getItems()) {
			try {
				validateItem(item);

				PaymentRequest requestPayload = new PaymentRequest(
						CoffeeType.valueOf(item.getCoffeeType().toUpperCase()),
						item.getPrice(),
						item.getCurrency(),
						item.getLoyaltyCardId()
				);

				sendWithRetry(restClient, item.getStoreId(), item.getIdempotencyKey(), requestPayload);
				item.setStatus("SUCCESS");
				bulkRequest.setSuccessfulRecords(bulkRequest.getSuccessfulRecords() + 1);

			} catch (ValidationException e) {
				log.warn("Validation failed for CSV record at line {}: {}", item.getLineNumber(), e.getMessage());
				item.setStatus("FAILED");
				item.setErrorMessage("Validation Error: " + e.getMessage());
				bulkRequest.setFailedRecords(bulkRequest.getFailedRecords() + 1);
			} catch (Exception e) {
				log.error("Failed to propagate record at line {} (key: {}): {}", item.getLineNumber(), item.getIdempotencyKey(), e.getMessage());
				item.setStatus("FAILED");
				item.setErrorMessage("Propagation Error: " + e.getMessage());
				bulkRequest.setFailedRecords(bulkRequest.getFailedRecords() + 1);
			}
			// Update database status iteratively so progress can be queried in real time
			bulkRequestRepository.saveAndFlush(bulkRequest);
		}

		bulkRequest.setStatus("DONE");
		bulkRequestRepository.saveAndFlush(bulkRequest);
		log.info("Bulk request ID {} finished processing.", requestId);
	}

	/**
	 * Fetches the current processing status of a bulk request.
	 */
	@Transactional(readOnly = true)
	public BulkRequestStatusResponse getBulkRequestStatus(Long requestId) {
		BulkRequest bulkRequest = bulkRequestRepository.findById(requestId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bulk request not found: " + requestId));

		List<BulkRequestStatusResponse.FailedRecordDetail> failures = bulkRequest.getItems().stream()
				.filter(item -> "FAILED".equals(item.getStatus()))
				.map(item -> new BulkRequestStatusResponse.FailedRecordDetail(
						item.getLineNumber(),
						item.getIdempotencyKey(),
						item.getErrorMessage()
				))
				.toList();

		return new BulkRequestStatusResponse(
				bulkRequest.getId(),
				bulkRequest.getStatus(),
				bulkRequest.getTotalRecords(),
				bulkRequest.getSuccessfulRecords(),
				bulkRequest.getFailedRecords(),
				failures
		);
	}

	private void sendWithRetry(RestClient restClient, String storeId, String idempotencyKey, PaymentRequest request) throws Exception {
		int maxAttempts = 4;
		int attempt = 0;
		long backoffMs = 100;
		boolean success = false;
		Exception lastException = null;

		while (attempt < maxAttempts && !success) {
			attempt++;
			try {
				ResponseEntity<PaymentResponse> response = restClient.post()
						.uri(externalUrl)
						.header(PaymentController.STORE_ID_HEADER, storeId)
						.header(PaymentController.IDEMPOTENCY_KEY_HEADER, idempotencyKey)
						.contentType(MediaType.APPLICATION_JSON)
						.body(request)
						.retrieve()
						.toEntity(PaymentResponse.class);

				if (response.getStatusCode().is2xxSuccessful()) {
					success = true;
					log.info("Successfully propagated payment with key {} (attempt {})", idempotencyKey, attempt);
				} else {
					throw new RuntimeException("Server returned status: " + response.getStatusCode());
				}
			} catch (HttpClientErrorException e) {
				log.warn("Non-retryable client error propagating key {} (attempt {}): {}", idempotencyKey, attempt, e.getMessage());
				throw new Exception("External system rejected request with 4xx: " + e.getResponseBodyAsString(), e);
			} catch (HttpServerErrorException e) {
				log.warn("Retryable server error propagating key {} (attempt {}): {}", idempotencyKey, attempt, e.getMessage());
				lastException = e;
			} catch (Exception e) {
				log.warn("Retryable network/unknown error propagating key {} (attempt {}): {}", idempotencyKey, attempt, e.getMessage());
				lastException = e;
			}

			if (!success && attempt < maxAttempts) {
				log.info("Backing off for {} ms before retry attempt {}", backoffMs, attempt + 1);
				Thread.sleep(backoffMs);
				backoffMs *= 2;
			}
		}

		if (!success) {
			throw new Exception("Failed to propagate payment after " + maxAttempts + " attempts. Last error: " +
					(lastException != null ? lastException.getMessage() : "Unknown"), lastException);
		}
	}

	private void validateItem(BulkPaymentItem item) throws ValidationException {
		String idempotencyKey = item.getIdempotencyKey();
		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new ValidationException("idempotencyKey is required");
		}

		String storeId = item.getStoreId();
		if (storeId == null || storeId.isBlank()) {
			throw new ValidationException("storeId is required");
		}

		String coffeeTypeStr = item.getCoffeeType();
		if (coffeeTypeStr == null || coffeeTypeStr.isBlank()) {
			throw new ValidationException("coffeeType is required");
		}
		try {
			CoffeeType.valueOf(coffeeTypeStr.toUpperCase());
		} catch (IllegalArgumentException e) {
			throw new ValidationException("Invalid coffee type: " + coffeeTypeStr);
		}

		BigDecimal price = item.getPrice();
		if (item.getValidationError() != null) {
			throw new ValidationException(item.getValidationError());
		}
		if (price == null) {
			throw new ValidationException("price is required");
		}
		if (price.compareTo(BigDecimal.ZERO) <= 0) {
			throw new ValidationException("price must be greater than zero");
		}
		if (price.scale() > 2) {
			throw new ValidationException("price may have at most 2 decimal places");
		}

		String currency = item.getCurrency();
		if (currency == null || currency.isBlank()) {
			throw new ValidationException("currency is required");
		}
		if (!currency.matches("^[A-Z]{3}$")) {
			throw new ValidationException("currency must be a 3-letter ISO-4217 code, e.g. EUR");
		}

		String loyaltyCardId = item.getLoyaltyCardId();
		if (loyaltyCardId == null || loyaltyCardId.isBlank()) {
			throw new ValidationException("loyaltyCardId is required");
		}
	}

	private static class ValidationException extends Exception {
		public ValidationException(String message) {
			super(message);
		}
	}
}
