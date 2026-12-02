import { readFile } from "node:fs/promises";
import path from "node:path";
import { NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(_request: Request, context: { params: Promise<{ id: string }> }) {
  try {
    const { id } = await context.params;
    if (!/^[0-9a-f-]{36}$/i.test(id) || !dbPool) return new NextResponse(null, { status: 404 });
    const result = await dbPool.query(
      "SELECT storage_key,mime_type FROM offer_documents WHERE id=$1", [id],
    );
    if (!result.rowCount) return new NextResponse(null, { status: 404 });
    const { storage_key: key, mime_type: mime } = result.rows[0] as { storage_key: string; mime_type: string };
    if (!/^[0-9a-f-]{36}\\.(jpg|png|webp)$/.test(key) || !["image/jpeg","image/png","image/webp"].includes(mime))
      return new NextResponse(null, { status: 404 });
    const root = path.resolve(process.env.VESUTIL_UPLOAD_DIR || path.join(process.cwd(), "var", "uploads"));
    const file = await readFile(path.join(root, key));
    return new NextResponse(new Uint8Array(file), {
      headers: {
        "Content-Type": mime,
        "Content-Length": String(file.length),
        "Cache-Control": "public, max-age=86400, immutable",
        "X-Content-Type-Options": "nosniff",
        "Content-Disposition": "inline",
      },
    });
  } catch {
    return new NextResponse(null, { status: 404 });
  }
}
