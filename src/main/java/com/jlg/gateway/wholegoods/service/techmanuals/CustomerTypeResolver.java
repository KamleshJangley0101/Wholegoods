package com.jlg.gateway.wholegoods.service.techmanuals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlg.gateway.wholegoods.WholeGoodsConstants;
import com.jlg.gateway.wholegoods.configuration.TechManualsProperties;
import com.jlg.gateway.wholegoods.dto.techmanuals.CustomerType;
import com.jlg.gateway.wholegoods.dto.techmanuals.CustomerTypeMappingDTO;
import com.jlg.gateway.wholegoods.exception.BadRequestException;
import com.jlg.gateway.wholegoods.exception.ErrorCode;
import com.jlg.gateway.wholegoods.exception.ErrorMessage;
import com.jlg.gateway.wholegoods.util.LogSanitizer;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;

/**
 * Works out the customer type for GET /api/v1/tech-manuals/updated and POST /api/v1/tech-manuals/search:
 * <ol>
 * <li>X-Customer-Type has a value: Traditional or Retail is used as is; anything else is a 400.</li>
 * <li>X-Customer-Type not sent (or blank): the first entry of techmanuals.customer-types whose
 * customerNumber matches X-Customer-Number.</li>
 * <li>No entry: Traditional.</li>
 * </ol>
 */
@Component
@RequiredArgsConstructor
public class CustomerTypeResolver {

	private static final Logger LOG = LoggerFactory.getLogger(CustomerTypeResolver.class);
	static final String HEADER_CUSTOMER_TYPE = "X-Customer-Type";

	private final TechManualsProperties properties;
	private final ObjectMapper objectMapper = new ObjectMapper();
	private List<CustomerTypeMappingDTO> mappings = Collections.emptyList();

	/** Parses the mapping once. A bad value is logged (without the value) and treated as empty. */
	@PostConstruct
	void loadMappings() {
		String json = properties.getCustomerTypes();
		try {
			List<CustomerTypeMappingDTO> parsed = objectMapper.readValue(json,
					new TypeReference<List<CustomerTypeMappingDTO>>() {
					});
			List<CustomerTypeMappingDTO> clean = new ArrayList<>();
			if (parsed != null) {
				for (CustomerTypeMappingDTO entry : parsed) {
					if (entry != null && StringUtils.isNotBlank(entry.getCustomerNumber())) {
						clean.add(entry);
					}
				}
			}
			mappings = Collections.unmodifiableList(clean);
			LOG.info("[TechManuals] techmanuals.customer-types loaded: {} entries", mappings.size());
		} catch (Exception ex) {
			mappings = Collections.emptyList();
			LOG.error("[TechManuals] techmanuals.customer-types is not a valid JSON array ({}): "
					+ "every request without X-Customer-Type will use Traditional", ex.getClass().getSimpleName());
		}
	}

	/**
	 * @param customerNumber X-Customer-Number (already checked as not blank)
	 * @param headerType     X-Customer-Type, may be null or blank
	 * @param prefix         log prefix
	 * @throws BadRequestException 400 when X-Customer-Type has a value other than Traditional or Retail
	 */
	public CustomerType resolve(String customerNumber, String headerType, String prefix) {
		// 1. Header has a value: use it, or reject it
		if (StringUtils.isNotBlank(headerType)) {
			Optional<CustomerType> type = CustomerType.fromHeader(headerType);
			if (type.isEmpty()) {
				String message = "Invalid " + HEADER_CUSTOMER_TYPE + " '" + headerType
						+ "'. Allowed values: Traditional, Retail";
				LOG.warn("{} {}", prefix, LogSanitizer.sanitize(message));
				List<ErrorCode> errors = new ArrayList<>();
				errors.add(new ErrorCode(HEADER_CUSTOMER_TYPE, "Allowed values: Traditional, Retail"));
				throw new BadRequestException(new ErrorMessage(HttpStatus.BAD_REQUEST.value(),
						WholeGoodsConstants.APP_NAME, WholeGoodsConstants.TECH_MANUALS_SERVICE, message, message, errors),
						message);
			}
			LOG.info("{} customerType={} (source=header)", prefix, type.get());
			return type.get();
		}

		// 2. Header not sent: first matching entry in the property
		String number = customerNumber.trim();
		for (CustomerTypeMappingDTO entry : mappings) {
			if (entry.getCustomerNumber().trim().equalsIgnoreCase(number)) {
				Optional<CustomerType> type = CustomerType.fromHeader(entry.getCustomerType());
				if (type.isPresent()) {
					LOG.info("{} customerType={} (source=property)", prefix, type.get());
					return type.get();
				}
				// 3. Configuration mistake: not the caller's fault, so no 400
				LOG.warn("{} techmanuals.customer-types has an invalid customerType '{}' for this customer: "
						+ "using TRADITIONAL", prefix, LogSanitizer.sanitize(entry.getCustomerType()));
				return CustomerType.TRADITIONAL;
			}
		}

		// 4. No entry: default
		LOG.info("{} customerType={} (source=default)", prefix, CustomerType.TRADITIONAL);
		return CustomerType.TRADITIONAL;
	}
}
