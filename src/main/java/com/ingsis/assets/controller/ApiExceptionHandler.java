package com.ingsis.assets.controller;

import com.ingsis.assets.service.AssetAlreadyExistsException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Traduce excepciones de dominio a respuestas HTTP (cuerpo RFC 7807 {@code ProblemDetail}). */
@RestControllerAdvice
public class ApiExceptionHandler {

  /** POST sobre un {@code snippetId} existente (o perdido en una carrera): 409 Conflict. */
  @ExceptionHandler(AssetAlreadyExistsException.class)
  public ProblemDetail handleAlreadyExists(AssetAlreadyExistsException ex) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT,
            "An asset already exists for snippetId "
                + ex.getSnippetId()
                + "; use PUT to replace it");
    problem.setTitle("Asset already exists");
    return problem;
  }
}
