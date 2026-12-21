package com.xoxoworld.billing.auth;

import com.xoxoworld.billing.config.BillingProperties;
import com.xoxoworld.billing.web.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Lets a request through only when sitequote signed it within the last five minutes; only health is public. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class HmacAuthFilter extends OncePerRequestFilter {

	/** The largest valid claim (200 trades, 100-character Korean names) is about 80 KB. */
	static final int MAX_BODY_BYTES = 256 * 1024;

	static final long MAX_SKEW_SECONDS = 300;

	private final String secret;

	private final Clock clock;

	public HmacAuthFilter(BillingProperties props) {
		this.secret = props.hmacSecret();
		this.clock = Clock.systemUTC();
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		// Exempt one exact URI, never a prefix: Spring decodes %xx and drops ;params before matching, so a
		// prefix test on the raw URI could be skipped by spelling /internal differently.
		return "/actuator/health".equals(request.getRequestURI());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
		if (body.length > MAX_BODY_BYTES) {
			reject(response, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, ErrorCode.INVALID_REQUEST);
			return;
		}
		if (!signedNow(request, body)) {
			reject(response, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.UNAUTHORIZED);
			return;
		}
		chain.doFilter(new ReplayableRequest(request, body), response);
	}

	private boolean signedNow(HttpServletRequest request, byte[] body) {
		long ts;
		try {
			ts = Long.parseLong(request.getHeader("X-Billing-Timestamp"));
		}
		catch (NumberFormatException e) {
			return false;
		}
		if (Math.abs(clock.instant().getEpochSecond() - ts) > MAX_SKEW_SECONDS) return false;
		String expected = Signature.sign(secret, ts, request.getMethod(), request.getRequestURI(), body);
		return Signature.matches(expected, request.getHeader("X-Billing-Signature"));
	}

	private static void reject(HttpServletResponse response, int status, ErrorCode code) throws IOException {
		response.setStatus(status);
		response.setContentType("application/json;charset=UTF-8");
		response.getWriter().write("{\"code\":\"" + code.code() + "\",\"message\":\"" + code.message() + "\"}");
	}

	/** The request with its body already read, so the controller can read it again. */
	private static final class ReplayableRequest extends HttpServletRequestWrapper {

		private final byte[] body;

		ReplayableRequest(HttpServletRequest request, byte[] body) {
			super(request);
			this.body = body;
		}

		@Override
		public ServletInputStream getInputStream() {
			ByteArrayInputStream in = new ByteArrayInputStream(body);
			return new ServletInputStream() {
				@Override
				public int read() {
					return in.read();
				}

				@Override
				public int read(byte[] b, int off, int len) {
					return in.read(b, off, len);
				}

				@Override
				public boolean isFinished() {
					return in.available() == 0;
				}

				@Override
				public boolean isReady() {
					return true;
				}

				@Override
				public void setReadListener(ReadListener listener) {
					throw new UnsupportedOperationException();
				}
			};
		}

		@Override
		public BufferedReader getReader() {
			return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
		}

		@Override
		public int getContentLength() {
			return body.length;
		}

		@Override
		public long getContentLengthLong() {
			return body.length;
		}

	}

}
