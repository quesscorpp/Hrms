import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Rate, Counter } from 'k6/metrics';

const checkInLatency = new Trend('checkin_duration', true);
const payrollCalcLatency = new Trend('payroll_calc_duration', true);
const errorRate = new Rate('errors');

const checkIn201 = new Counter('checkin_201_created');
const checkIn400 = new Counter('checkin_400_bad_request');
const checkIn403 = new Counter('checkin_403_forbidden');
const payroll200 = new Counter('payroll_200_ok');
const payroll400 = new Counter('payroll_400_or_409_conflict');
const payroll403 = new Counter('payroll_403_forbidden');

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const AUTH_TOKEN = __ENV.AUTH_TOKEN || '';
const PAYROLL_MONTH = __ENV.PAYROLL_MONTH || '2027-02';

const MIN_EMP_ID = Number(__ENV.MIN_EMP_ID || 8);
const MAX_EMP_ID = Number(__ENV.MAX_EMP_ID || 16);
const EMP_SPAN = Math.max(1, MAX_EMP_ID - MIN_EMP_ID + 1);

export const options = {
  stages: [
    { duration: '30s', target: 100 }, // Warm up
    { duration: '1m', target: 500 },  // Ramp to 500 concurrent users
    { duration: '2m', target: 500 },  // Hold 500 concurrent users
    { duration: '30s', target: 0 },   // Ramp down
  ],
  thresholds: {
    'http_req_duration': ['p(95)<500'],
    'checkin_duration': ['p(95)<500'],
    'payroll_calc_duration': ['p(95)<500'],
    'errors': ['rate<0.01'],
  },
};

function getHeaders() {
  const headers = { 'Content-Type': 'application/json' };
  if (AUTH_TOKEN) {
    headers['Authorization'] = AUTH_TOKEN.startsWith('Bearer ')
      ? AUTH_TOKEN
      : `Bearer ${AUTH_TOKEN}`;
  }
  return headers;
}

function recordStatus(res, type) {
  if (type === 'checkin') {
    if (res.status === 201) checkIn201.add(1);
    else if (res.status === 400) checkIn400.add(1);
    else if (res.status === 403) checkIn403.add(1);
  } else if (type === 'payroll') {
    if (res.status === 200) payroll200.add(1);
    else if (res.status === 400 || res.status === 409) payroll400.add(1);
    else if (res.status === 403) payroll403.add(1);
  }
}

export default function () {
  const headers = getHeaders();
  const offset = (((__VU - 1) * 50 + __ITER) % EMP_SPAN);
  const empId = MIN_EMP_ID + offset;

  // 1. Critical Endpoint A: Employee Check-In
  const checkInRes = http.post(
    `${BASE_URL}/api/v1/attendance/check-in`,
    JSON.stringify({ employeeId: empId }),
    { headers, tags: { endpoint: 'check-in' } }
  );

  checkInLatency.add(checkInRes.timings.duration);
  recordStatus(checkInRes, 'checkin');

  const checkInOk = check(checkInRes, {
    'check-in responded cleanly (201, 400, or locked 403)': (r) =>
      r.status === 201 || r.status === 400 || r.status === 403,
  });
  if (!checkInOk && __ITER === 0 && __VU <= 3) {
    console.log(`Check-in failed [empId=${empId}]: status=${checkInRes.status} body=${checkInRes.body}`);
  }
  errorRate.add(!checkInOk);

  sleep(0.5);

  // 2. Critical Endpoint B: Payroll Calculation
  const payrollRes = http.post(
    `${BASE_URL}/api/v1/payroll/process/${PAYROLL_MONTH}`,
    null,
    { headers, tags: { endpoint: 'payroll-calc' } }
  );

  payrollCalcLatency.add(payrollRes.timings.duration);
  recordStatus(payrollRes, 'payroll');

  const payrollOk = check(payrollRes, {
    'payroll calc responded cleanly (200 or 400/409)': (r) =>
      r.status === 200 || r.status === 400 || r.status === 409,
  });
  if (!payrollOk && __ITER === 0 && __VU <= 3) {
    console.log(`Payroll failed [month=${PAYROLL_MONTH}]: status=${payrollRes.status} body=${payrollRes.body}`);
  }
  errorRate.add(!payrollOk);

  sleep(1);
}