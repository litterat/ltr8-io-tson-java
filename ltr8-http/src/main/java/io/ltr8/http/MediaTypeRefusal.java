package io.ltr8.http;

import io.ltr8.http.MediaTypeSyntaxException.Reason;

/**
 * A media type refused, as a value: what {@link MediaType#judge} answers instead of throwing, so the forms that do
 * not throw build no exception, and the throwing ones build it from this.
 */
record MediaTypeRefusal(Reason reason, int index, String detail) {

    MediaTypeSyntaxException exception(String text) {
        return new MediaTypeSyntaxException(reason, index, detail, text);
    }
}
