package space.harbour.cloud.payments;

import jakarta.persistence.*;
import java.math.BigDecimal;

/**
 * JPA Entity representing a single payment item record within a bulk propagation job.
 */
@Entity
@Table(name = "bulk_payment_items")
public class BulkPaymentItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private int lineNumber;
	private String storeId;
	private String idempotencyKey;
	private String coffeeType;
	private BigDecimal price;
	private String currency;
	private String loyaltyCardId;

	private String status; // PENDING, SUCCESS, FAILED
	private String validationError;
	@Column(length = 1024)
	private String errorMessage;

	public BulkPaymentItem() {
	}

	public BulkPaymentItem(int lineNumber, String storeId, String idempotencyKey, String coffeeType,
							BigDecimal price, String currency, String loyaltyCardId) {
		this.lineNumber = lineNumber;
		this.storeId = storeId;
		this.idempotencyKey = idempotencyKey;
		this.coffeeType = coffeeType;
		this.price = price;
		this.currency = currency;
		this.loyaltyCardId = loyaltyCardId;
		this.status = "PENDING";
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public int getLineNumber() {
		return lineNumber;
	}

	public void setLineNumber(int lineNumber) {
		this.lineNumber = lineNumber;
	}

	public String getStoreId() {
		return storeId;
	}

	public void setStoreId(String storeId) {
		this.storeId = storeId;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public void setIdempotencyKey(String idempotencyKey) {
		this.idempotencyKey = idempotencyKey;
	}

	public String getCoffeeType() {
		return coffeeType;
	}

	public void setCoffeeType(String coffeeType) {
		this.coffeeType = coffeeType;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public void setPrice(BigDecimal price) {
		this.price = price;
	}

	public String getCurrency() {
		return currency;
	}

	public void setCurrency(String currency) {
		this.currency = currency;
	}

	public String getLoyaltyCardId() {
		return loyaltyCardId;
	}

	public void setLoyaltyCardId(String loyaltyCardId) {
		this.loyaltyCardId = loyaltyCardId;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getValidationError() {
		return validationError;
	}

	public void setValidationError(String validationError) {
		this.validationError = validationError;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}
}
