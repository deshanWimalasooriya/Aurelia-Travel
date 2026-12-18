import { describe, it, expect } from 'vitest';
import { keepIfUnchanged } from '../hooks/usePolling.js';

describe('keepIfUnchanged', () => {
  it('keeps the same array when the poll returned the same messages', () => {
    const prev = [{ id: 1 }, { id: 2, is_read: 0 }];
    expect(keepIfUnchanged(prev, [{ id: 1 }, { id: 2, is_read: 0 }])).toBe(prev);
    const empty = [];
    expect(keepIfUnchanged(empty, [])).toBe(empty);
  });

  it('takes the new list when a message arrived or was read', () => {
    const prev = [{ id: 1 }];
    const grown = [{ id: 1 }, { id: 2 }];
    expect(keepIfUnchanged(prev, grown)).toBe(grown);
    const read = [{ id: 1, is_read: 1 }];
    expect(keepIfUnchanged([{ id: 1, is_read: 0 }], read)).toBe(read);
  });

  it('treats a missing payload as an empty list', () => {
    expect(keepIfUnchanged([{ id: 1 }], undefined)).toEqual([]);
  });
});
