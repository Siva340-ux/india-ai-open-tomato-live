package com.tomatolive.tomato_live_dispatch.domain;

public enum Role {
	CUSTOMER,
	RESTAURANT,
	RIDER,
	ADMIN;

	public String wire() {
		return name().toLowerCase();
	}
}
