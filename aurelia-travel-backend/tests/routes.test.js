/**
 * BUG-03 / BUG-04: static route checks for every router.
 *  - A param route (`/:id`) declared before a static route of the same shape
 *    (`/mine`) swallows it. Express matches in declaration order.
 *  - checkRole() only accepts the real role names.
 */
const fs = require('fs');
const path = require('path');

const ROUTES_DIR = path.join(__dirname, '..', 'API', 'routes');

// [{ method, path }] in declaration order, from an Express router's stack.
const routesOf = (router) =>
  router.stack
    .filter((layer) => layer.route)
    .flatMap((layer) => Object.keys(layer.route.methods).map((method) => ({ method, path: layer.route.path })));

const segments = (p) => p.split('/').filter(Boolean);

// Would `earlier` match every request meant for `later`?
const shadows = (earlier, later) => {
  const a = segments(earlier);
  const b = segments(later);
  if (a.length !== b.length || earlier === later) return false;
  return a.every((seg, i) => seg.startsWith(':') || seg === b[i]) && b.some((seg, i) => !seg.startsWith(':') && a[i].startsWith(':'));
};

describe.each(fs.readdirSync(ROUTES_DIR).filter((f) => f.endsWith('.js')))('%s', (file) => {
  it('declares static paths before the param paths that would shadow them', () => {
    const routes = routesOf(require(path.join(ROUTES_DIR, file)));
    const problems = [];
    routes.forEach((later, j) => {
      routes.slice(0, j).forEach((earlier) => {
        if (earlier.method === later.method && shadows(earlier.path, later.path)) {
          problems.push(`${later.method.toUpperCase()} ${later.path} is shadowed by ${earlier.path}`);
        }
      });
    });
    expect(problems).toEqual([]);
  });
});

describe('checkRole', () => {
  const { checkRole } = require('../API/middleware/authMiddleware');
  const { ROLES } = require('../API/constants/roles');

  it('only knows the three real roles', () => {
    expect(Object.values(ROLES).sort()).toEqual(['admin', 'hotel_manager', 'user']);
  });

  it('throws at startup for an unknown role name', () => {
    expect(() => checkRole('HotelManager')).toThrow(/unknown role/i);
    expect(() => checkRole(ROLES.ADMIN, ROLES.MANAGER)).not.toThrow();
  });
});
