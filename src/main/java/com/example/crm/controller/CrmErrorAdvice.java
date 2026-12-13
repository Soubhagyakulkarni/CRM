package com.example.crm.controller;

import com.example.crm.service.AiRequestLimitException;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Shows a safe, friendly page for access, missing-record, and unexpected errors.
 */
@ControllerAdvice
public class CrmErrorAdvice {

    private static final Logger log = LoggerFactory.getLogger(CrmErrorAdvice.class);
    private static final String ERROR_VIEW = "error/general";

    /**
     * Shows an access-denied message without exposing record details.
     *
     * @param model page model
     * @return friendly error page
     */
    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String accessDenied(Model model) {
        return renderError(
                model,
                HttpStatus.FORBIDDEN,
                "Access denied",
                "You do not have permission to access this CRM page or lead.");
    }

    /**
     * Shows a friendly message when a requested lead no longer exists.
     *
     * @param model page model
     * @return friendly error page
     */
    @ExceptionHandler(EntityNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String notFound(Model model) {
        return renderError(
                model,
                HttpStatus.NOT_FOUND,
                "Record not found",
                "The requested CRM record could not be found.");
    }

    /**
     * Shows a safe message when the user or AI provider capacity limit is reached.
     *
     * @param exception rate-limit detail
     * @param model page model
     * @return general CRM error view
     */
    @ExceptionHandler(AiRequestLimitException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    public String aiLimit(AiRequestLimitException exception, Model model) {
        return renderError(
                model,
                HttpStatus.TOO_MANY_REQUESTS,
                "Please wait a moment",
                exception.getMessage());
    }

    /**
     * Logs an unexpected server failure and shows a non-sensitive message.
     *
     * @param exception unexpected failure
     * @param model page model
     * @return friendly error page
     */
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String unexpected(Exception exception, Model model) {
        log.error("Unexpected CRM web request failure.", exception);
        return renderError(
                model,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong",
                "We could not complete that request. Please try again.");
    }

    private String renderError(Model model, HttpStatus status, String title, String message) {
        model.addAttribute("errorTitle", title);
        model.addAttribute("errorMessage", message);
        model.addAttribute("errorCode", status.value());
        return ERROR_VIEW;
    }
}
