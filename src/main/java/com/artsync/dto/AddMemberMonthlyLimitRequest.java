package com.artsync.dto;

import jakarta.validation.constraints.Min;

public record AddMemberMonthlyLimitRequest(
        @Min(value = 1, message = "추가할 한도는 1 이상이어야 합니다.")
        int amount
) {}
