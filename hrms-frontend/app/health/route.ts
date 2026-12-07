// Health check for the ALB target group (GET /health on port 3000).
// Always answers 200 while the server is running; it does not call the backend.
export const dynamic = "force-dynamic";

export function GET() {
  return Response.json({ status: "ok" });
}
