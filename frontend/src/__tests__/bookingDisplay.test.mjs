import { describe, it, expect } from 'vitest';
import { countNights, formatDay, formatDeadline, paymentLabel } from '../utils/bookingDisplay.js';

describe('booking display', () => {
  it('keeps booking dates on the same calendar day', () => {
    expect(formatDay('2026-12-24')).toBe('Thu, Dec 24');
    expect(countNights('2026-12-24', '2026-12-26')).toBe(2);
    expect(countNights('2026-12-31', '2027-01-01')).toBe(1);
  });

  it('shows cancellation deadlines in Sri Lanka time', () => {
    expect(formatDeadline('2027-03-08T10:00:00Z')).toBe('8 Mar 2027, 15:30 (Sri Lanka time)');
  });

  it('never calls an unpaid booking paid', () => {
    expect(paymentLabel({ status: 'confirmed', payment_method: 'card' })).toBe('Not paid yet');
    expect(paymentLabel({ status: 'confirmed', payment_method: 'arrival' })).toBe('Pay at the hotel');
    expect(paymentLabel({ status: 'cancelled', payment_method: 'card' })).toBe('None due');
    expect(paymentLabel({ status: 'completed', payment_status: 'paid' })).toBe('paid');
  });
});
