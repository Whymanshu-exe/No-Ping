const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api/notifications';

export const CHANNELS = ['EMAIL', 'SMS', 'IN_APP'];

export const STATUSES = ['PENDING', 'PROCESSING', 'SENT', 'FAILED'];

// Mirrors NotificationService.updateStatus state machine
export const ALLOWED_TRANSITIONS = {
  PENDING: [{ status: 'PROCESSING', label: 'Start Processing', variant: 'primary' }],
  PROCESSING: [
    { status: 'SENT', label: 'Mark Sent', variant: 'success' },
    { status: 'FAILED', label: 'Mark Failed', variant: 'danger' },
  ],
  FAILED: [{ status: 'PROCESSING', label: 'Retry', variant: 'primary' }],
  SENT: [],
};

export class ApiError extends Error {
  constructor(message, status, fieldErrors = null) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

async function request(path, options = {}) {
  let response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      headers: {
        'Content-Type': 'application/json',
        ...options.headers,
      },
      ...options,
    });
  } catch {
    throw new ApiError(
      'Unable to reach the backend API. Make sure Spring Boot is running on http://localhost:8080.',
      0
    );
  }

  if (response.status === 204) {
    return null;
  }

  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = null;
    }
  }

  if (!response.ok) {
    if (response.status === 400 && data && typeof data === 'object' && !data.error) {
      const firstMessage = Object.values(data)[0] || 'Validation failed';
      throw new ApiError(String(firstMessage), 400, data);
    }
    const message =
      (data && (data.error || data.message)) ||
      `Request failed with status ${response.status}`;
    throw new ApiError(message, response.status);
  }

  return data;
}

export function fetchAllNotifications() {
  return request('');
}

export function fetchNotificationById(id) {
  return request(`/${encodeURIComponent(id.trim())}`);
}

export function fetchNotificationsByRecipient(recipient) {
  return request(`/recipient/${encodeURIComponent(recipient.trim())}`);
}

export function fetchNotificationsByStatus(status) {
  return request(`/status/${encodeURIComponent(status)}`);
}

export function createNotification(payload) {
  return request('', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function updateNotificationStatus(id, status) {
  return request(
    `/${encodeURIComponent(id)}/status?status=${encodeURIComponent(status)}`,
    { method: 'PATCH' }
  );
}

export function deleteNotification(id) {
  return request(`/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  });
}

export function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;

  const now = new Date();
  const sameDay =
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate();
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const isYesterday =
    date.getFullYear() === yesterday.getFullYear() &&
    date.getMonth() === yesterday.getMonth() &&
    date.getDate() === yesterday.getDate();

  const time = date.toLocaleString(undefined, {
    hour: 'numeric',
    minute: '2-digit',
  });

  if (sameDay) return `Today, ${time}`;
  if (isYesterday) return `Yesterday, ${time}`;

  const sameYear = date.getFullYear() === now.getFullYear();
  const day = date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    ...(sameYear ? {} : { year: 'numeric' }),
  });
  return `${day}, ${time}`;
}
