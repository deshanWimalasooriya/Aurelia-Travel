import DOMPurify from 'dompurify';

// Rich text from hotel managers (room descriptions) is shown as HTML. Only basic
// formatting survives: no scripts, event handlers, iframes, forms or styles (NS-05).
const ALLOWED_TAGS = ['b', 'strong', 'i', 'em', 'u', 'p', 'div', 'br', 'ul', 'ol', 'li', 'a', 'span', 'blockquote'];
const ALLOWED_ATTR = ['href', 'title'];

let hookInstalled = false;

function installLinkHook() {
  if (hookInstalled) return;
  // Links open in a new tab without giving the new page a handle on this one.
  DOMPurify.addHook('afterSanitizeAttributes', (node) => {
    if (node.tagName === 'A') {
      node.setAttribute('target', '_blank');
      node.setAttribute('rel', 'noopener noreferrer nofollow');
    }
  });
  hookInstalled = true;
}

export function sanitizeHtml(dirty) {
  if (dirty == null) return '';
  installLinkHook();
  return DOMPurify.sanitize(String(dirty), {
    ALLOWED_TAGS,
    ALLOWED_ATTR,
    ALLOWED_URI_REGEXP: /^(?:https?:|mailto:)/i,
  });
}
