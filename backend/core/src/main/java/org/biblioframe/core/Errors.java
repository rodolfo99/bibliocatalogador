package org.biblioframe.core;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class Errors {
  @ExceptionHandler(Problem.class)
  ResponseEntity<ProblemDetail> domain(Problem e) {
    return response(e.status, e.getMessage());
  }

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<ProblemDetail> validation(Exception e) {
    String message =
        e instanceof MethodArgumentNotValidException v
            ? v.getBindingResult().getFieldErrors().stream()
                .map(x -> x.getField() + ": " + x.getDefaultMessage())
                .collect(java.util.stream.Collectors.joining("; "))
            : "Solicitud inválida. Revise los campos y sus tipos.";
    return response(400, message);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ProblemDetail> integrity(Exception e) {
    return response(409, "Hay un dato duplicado o una relación que impide esta operación.");
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ProblemDetail> forbidden(Exception e) {
    return response(403, "Su cuenta no tiene permiso para este módulo.");
  }

  private ResponseEntity<ProblemDetail> response(int s, String msg) {
    return ResponseEntity.status(s)
        .body(ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(s), msg));
  }
}
