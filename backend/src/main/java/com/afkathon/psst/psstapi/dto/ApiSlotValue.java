package com.afkathon.psst.psstapi.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.List;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "kind")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ApiSlotValue.Idea.class, name = "idea"),
        @JsonSubTypes.Type(value = ApiSlotValue.Answer.class, name = "answer"),
        @JsonSubTypes.Type(value = ApiSlotValue.Research.class, name = "research"),
        @JsonSubTypes.Type(value = ApiSlotValue.Estimate.class, name = "estimate")
})
public sealed interface ApiSlotValue
        permits ApiSlotValue.Idea, ApiSlotValue.Answer, ApiSlotValue.Research, ApiSlotValue.Estimate {

    @JsonIgnore
    String kind();

    record Idea(String text) implements ApiSlotValue {
        @Override
        public String kind() {
            return "idea";
        }
    }

    record Answer(String text) implements ApiSlotValue {
        @Override
        public String kind() {
            return "answer";
        }
    }

    record Research(List<String> evidenceIds) implements ApiSlotValue {
        public Research {
            evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        }

        @Override
        public String kind() {
            return "research";
        }
    }

    record Estimate(String text, String assumptions, List<String> evidenceIds) implements ApiSlotValue {
        public Estimate {
            evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        }

        @Override
        public String kind() {
            return "estimate";
        }
    }
}
