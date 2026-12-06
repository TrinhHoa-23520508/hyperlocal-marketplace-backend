package vn.edu.uit.nearby.nearby_backend.shared.security;

/**
 * {@code @PreAuthorize} expressions of the Admin Console permissions; every handler under
 * {@code /api/v1/admin/**} outside {@code /admin/auth/**} carries one of them (plan A3,
 * {@code AdminEndpointCoverageTests}). The expression only checks the permission: the
 * admin-web session itself (client ADMIN_WEB, TOTP passed) is enforced for the whole path
 * by {@link AdminSessionAuthorizationManager}.
 */
public final class AdminPermissions {

	private static final String HAS_AUTHORITY = "hasAuthority('" + AdminPermission.AUTHORITY_PREFIX;

	private static final String END = "')";

	public static final String STATISTICS_READ = HAS_AUTHORITY + "STATISTICS_READ" + END;

	public static final String REPORTS_MANAGE = HAS_AUTHORITY + "REPORTS_MANAGE" + END;

	public static final String USER_360_VIEW = HAS_AUTHORITY + "USER_360_VIEW" + END;

	public static final String SANCTIONS_MANAGE = HAS_AUTHORITY + "SANCTIONS_MANAGE" + END;

	public static final String DISPUTES_DECIDE = HAS_AUTHORITY + "DISPUTES_DECIDE" + END;

	public static final String DISPUTES_APPROVE_MONEY = HAS_AUTHORITY + "DISPUTES_APPROVE_MONEY" + END;

	public static final String FINANCE_OPERATE = HAS_AUTHORITY + "FINANCE_OPERATE" + END;

	public static final String AUDIT_READ = HAS_AUTHORITY + "AUDIT_READ" + END;

	public static final String STAFF_MANAGE = HAS_AUTHORITY + "STAFF_MANAGE" + END;

	private AdminPermissions() {
	}

	public static String expressionFor(AdminPermission permission) {
		return HAS_AUTHORITY + permission.name() + END;
	}

}
