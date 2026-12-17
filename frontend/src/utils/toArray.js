/**
 * Safely coerces wrapped, paginated, or malformed API responses into a JavaScript Array.
 * Handles direct arrays as well as Spring Boot { content: [...] }, { data: [...] }, or custom keys.
 */
export const toArray = (value, ...keys) => {
  if (Array.isArray(value)) return value;
  for (const key of ['content', 'data', 'items', ...keys]) {
    if (Array.isArray(value?.[key])) return value[key];
  }
  return [];
};
