/**
 * The values an HTTP field carries, each to its RFC.
 *
 * <ul>
 *   <li>{@link io.ltr8.http.MediaType} -- an RFC 6838 media type with RFC 9110 parameters, and
 *       {@link io.ltr8.http.MediaTypeParser}, which narrows it by parameters, top-level type and RFC 6839 suffix, and
 *       takes the caller's {@link io.ltr8.http.MediaTypeValue} and {@link io.ltr8.http.MediaTypeRefusal}.</li>
 * </ul>
 */
package io.ltr8.http;
