package com.dariomarranti.hotelassistant.domain;

import java.util.List;

public record SearchCountResult(String searchId, String hotelId, String checkIn, String checkOut,
                                List<Integer> ages, long count) {
}
