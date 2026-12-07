// The signed-in person. The server enforces every rule; this only decides what to show.
const ORDER = ['VIEWER', 'ANALYST', 'MANAGER', 'ADMIN'];

export const session = { user: null };

export function can(role) {
  return !!session.user && ORDER.indexOf(session.user.role) >= ORDER.indexOf(role);
}

export function roleLabel(role) {
  return role.charAt(0) + role.slice(1).toLowerCase();
}
