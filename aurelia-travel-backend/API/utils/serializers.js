/**
 * Response serializers: the ONLY way user rows should leave the API.
 *
 * Deny-list by pattern so that new sensitive columns (anything containing
 * password / secret / token / otp) are hidden by default (SEC-02).
 */
const SENSITIVE_USER_FIELD = /password|secret|token|otp/i;

function toPublicUser(user) {
  if (!user) return null;
  const out = {};
  for (const [key, value] of Object.entries(user)) {
    if (!SENSITIVE_USER_FIELD.test(key)) out[key] = value;
  }
  if ('is_verified' in out) out.is_verified = !!out.is_verified;
  if ('is_two_factor_enabled' in out) out.is_two_factor_enabled = !!out.is_two_factor_enabled;
  return out;
}

module.exports = { toPublicUser, SENSITIVE_USER_FIELD };
