package com.jlg.gateway.wholegoods.dto.techmanuals;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Getter;
import lombok.Setter;

/** One entry of techmanuals.customer-types: the customer type to use for a customer number. */
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class CustomerTypeMappingDTO {

	private String customerNumber;
	/** "Traditional" or "Retail". */
	private String customerType;
}
