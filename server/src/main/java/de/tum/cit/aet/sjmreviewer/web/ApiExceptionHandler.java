package de.tum.cit.aet.sjmreviewer.web;

import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ApiError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class ApiExceptionHandler {

	static final String BAD_REQUEST = "The request was not understood. Reload the page and try again.";

	static final String SERVER_ERROR = "Something went wrong on the server. Try again.";

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ApiError> handleApi(ApiException e) {
		return ResponseEntity.status(e.getStatus()).body(new ApiError(e.getMessage()));
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ResponseEntity<ApiError> handleTooLarge(MaxUploadSizeExceededException e) {
		return ResponseEntity.status(HttpStatusCode.valueOf(413))
				.body(new ApiError("Too much at once: each file can have 10 MB, all files together 100 MB."));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, TypeMismatchException.class })
	public ResponseEntity<ApiError> handleUnreadable(Exception e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(BAD_REQUEST));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiError> handleOther(Exception e) {
		if (e instanceof ErrorResponse response) {
			HttpStatusCode status = response.getStatusCode();
			String message = status.value() == 404 ? "Not found." : status.is4xxClientError() ? BAD_REQUEST : SERVER_ERROR;
			if (status.is5xxServerError()) {
				log.error("Request failed", e);
			}
			return ResponseEntity.status(status).body(new ApiError(message));
		}
		log.error("Request failed", e);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ApiError(SERVER_ERROR));
	}
}
