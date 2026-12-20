package com.smallteams.notes.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.smallteams.notes.common.exception.AiRateLimitException;
import com.smallteams.notes.common.exception.AiServiceUnavailableException;
import com.smallteams.notes.common.exception.ConflictException;
import com.smallteams.notes.common.exception.ResourceNotFoundException;
import com.smallteams.notes.common.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalExceptionHandlerUnitTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void mapsDomainExceptionsToExpectedHttpStatuses() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/notes/123");

        assertThat(handler.handleNotFound(new ResourceNotFoundException("Not found"), req).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(handler.handleConflict(new ConflictException("Duplicate"), req).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(handler.handleUnauthorized(new UnauthorizedException("Bad creds"), req).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(handler.handleAiRateLimit(new AiRateLimitException("429"), req).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(handler.handleAiUnavailable(new AiServiceUnavailableException("503"), req).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
