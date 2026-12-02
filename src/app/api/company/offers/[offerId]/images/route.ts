import { randomUUID } from "node:crypto";
import { mkdir, unlink, writeFile } from "node:fs/promises";
import path from "node:path";
import { NextRequest, NextResponse } from "next/server";
import { dbPool } from "@/lib/db/pool";
import { audit, companyContext, writeRoles } from "@/lib/company/api";
import { csrfFailure, requestOriginAllowed } from "@/lib/auth/security";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const MAX_FILE_SIZE = 8 * 1024 * 1024;
const imageTypes = {
  "image/jpeg": { extension: "jpg", signature: (b: Buffer) => b.length > 3 && b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff },
  "image/png": { extension: "png", signature: (b: Buffer) => b.length > 8 && b.subarray(0, 8).equals(Buffer.from([137,80,78,71,13,10,26,10])) },
  "image/webp": { extension: "webp", signature: (b: Buffer) => b.length > 12 && b.toString("ascii", 0, 4) === "RIFF" && b.toString("ascii", 8, 12) === "WEBP" },
};

function uploadRoot() {
  return path.resolve(process.env.VESUTIL_UPLOAD_DIR || path.join(process.cwd(), "var", "uploads"));
}

export async function POST(request: NextRequest, context: { params: Promise<{ offerId: string }> }) {
  if (!requestOriginAllowed(request)) return csrfFailure();
  try {
    const auth = await companyContext(request, writeRoles);
    if ("response" in auth) return auth.response;
    if (!auth.company) return NextResponse.json({ error: "Компания не найдена." }, { status: 404 });
    const { offerId } = await context.params;
    if (!/^[0-9a-f-]{36}$/i.test(offerId)) return NextResponse.json({ error: "Некорректное предложение." }, { status: 400 });

    const offer = await dbPool!.query(
      `SELECT o.id::text FROM offers o JOIN branches b ON b.id=o.branch_id
       WHERE o.id=$1 AND b.company_id=$2`, [offerId, auth.company.id],
    );
    if (!offer.rowCount) return NextResponse.json({ error: "Предложение не найдено." }, { status: 404 });

    const form = await request.formData();
    const file = form.get("file");
    if (!(file instanceof File)) return NextResponse.json({ error: "Выберите файл изображения." }, { status: 400 });
    if (file.size < 1 || file.size > MAX_FILE_SIZE) return NextResponse.json({ error: "Размер фотографии должен быть не более 8 МБ." }, { status: 413 });
    const mimeType = file.type.toLowerCase() as keyof typeof imageTypes;
    const type = imageTypes[mimeType];
    if (!type) return NextResponse.json({ error: "Поддерживаются только JPG, PNG и WebP." }, { status: 415 });

    const bytes = Buffer.from(await file.arrayBuffer());
    if (!type.signature(bytes)) return NextResponse.json({ error: "Файл не соответствует формату изображения." }, { status: 415 });
    const storageKey = randomUUID() + "." + type.extension;
    const root = uploadRoot();
    await mkdir(root, { recursive: true });
    const fullPath = path.join(root, storageKey);
    await writeFile(fullPath, bytes, { flag: "wx" });

    let imageId: string;
    try {
      const originalName = file.name.replace(/[^a-zA-Z0-9._-]/g, "_").slice(0, 160) || "photo";
      const saved = await dbPool!.query(
        `INSERT INTO offer_documents(offer_id,storage_key,original_file_name,mime_type,file_size_bytes)
         VALUES($1,$2,$3,$4,$5) RETURNING id::text`,
        [offerId, storageKey, originalName, mimeType, bytes.length],
      );
      imageId = saved.rows[0].id;
    } catch (error) {
      await unlink(fullPath).catch(() => undefined);
      throw error;
    }
    await audit(auth.company.id, auth.user.id, "offer_image", imageId, "offer.image_uploaded", { offerId, mimeType, size: bytes.length });
    return NextResponse.json({ success: true, id: imageId, imageUrl: "/api/media/" + imageId }, { status: 201 });
  } catch {
    return NextResponse.json({ error: "Не удалось загрузить фотографию." }, { status: 503 });
  }
}
