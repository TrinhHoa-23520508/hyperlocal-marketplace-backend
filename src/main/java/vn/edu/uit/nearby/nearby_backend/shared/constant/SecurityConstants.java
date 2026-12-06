package vn.edu.uit.nearby.nearby_backend.shared.constant;

public final class SecurityConstants {

	public static final String BEARER_SCHEME = "Bearer";

	public static final String BEARER_PREFIX = BEARER_SCHEME + " ";

	public static final String OPENAPI_BEARER_SCHEME = "bearerAuth";

	public static final String ROLES_CLAIM = "roles";

	public static final String SESSION_CLAIM = "sid";

	public static final String AUTHORITY_PREFIX = "ROLE_";

	public static final int REFRESH_TOKEN_BYTES = 32;

	// Admin Console (FR-AD-01, NFR-30, plan moderation-admin A3)

	public static final String ADMIN_ROLES_CLAIM = "adminRoles";

	public static final String CLIENT_CLAIM = "client";

	public static final String MFA_CLAIM = "mfa";

	public static final String ADMIN_WEB_CLIENT = "ADMIN_WEB";

	// End of Admin block

	private SecurityConstants() {
	}

}
