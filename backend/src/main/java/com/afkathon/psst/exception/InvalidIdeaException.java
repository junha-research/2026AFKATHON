package com.afkathon.psst.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

public class InvalidIdeaException extends ApiException {

    public InvalidIdeaException(String message, List<String> hints) {
        super(HttpStatus.BAD_REQUEST, "INVALID_IDEA_INPUT", message, false, hints);
    }
}
