package com.dariomarranti.hotelassistant.eval;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record EvalDataset(
        String version,
        List<EvalCase> cases
) {}