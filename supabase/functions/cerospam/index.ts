// ===== LIBRERÍAS =====
import { createClient } from "npm:@supabase/supabase-js@2";
import { AwsClient } from "npm:aws4fetch@1";

// ===== CONFIGURACIÓN (las claves van en Supabase > Edge Functions > Secrets) =====
const env = (k: string) => Deno.env.get(k) ?? "";
const db = createClient(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"));
const MAX = 8 * 1024 * 1024;
const texto = (t: string, status = 200) => new Response(t, { status, headers: { "Content-Type": "text/plain; charset=utf-8" } });

// ===== RESPALDO DE CONTACTOS: cada cuenta solo puede leer y escribir el suyo =====
Deno.serve(async (req) => {
  try {
    const token = req.headers.get("Authorization")?.replace("Bearer ", "") ?? "";
    const { data } = await db.auth.getUser(token);
    const u = data.user;
    if (!u || !u.email_confirmed_at) return texto("Vuelve a entrar con tu correo.", 401);
    if (!env("CERO_B2_KEY_ID") || !env("CERO_B2_APP_KEY")) return texto("Faltan las claves de Backblaze.", 500);

    const b2 = new AwsClient({ accessKeyId: env("CERO_B2_KEY_ID"), secretAccessKey: env("CERO_B2_APP_KEY"), service: "s3", region: "us-east-005" });
    const url = "https://s3.us-east-005.backblazeb2.com/" + (env("CERO_B2_BUCKET") || "cerospam-respaldos") + "/" + u.id + ".vcf";

    if (req.method === "PUT") {
      if (Number(req.headers.get("content-length")) > MAX) return texto("El respaldo es demasiado grande.", 413);
      const cuerpo = await req.arrayBuffer();
      if (!cuerpo.byteLength || cuerpo.byteLength > MAX) return texto("Respaldo vacío o demasiado grande.", 400);
      const r = await b2.fetch(url, { method: "PUT", body: cuerpo, headers: { "Content-Type": "text/x-vcard" } });
      return r.ok ? texto("ok") : texto("Backblaze rechazó el respaldo (" + r.status + ").", 502);
    }
    if (req.method === "GET") {
      const r = await b2.fetch(url);
      if (r.status === 404) return texto("Todavía no tienes un respaldo guardado.", 404);
      return r.ok ? new Response(r.body, { headers: { "Content-Type": "text/x-vcard" } }) : texto("Backblaze no respondió (" + r.status + ").", 502);
    }
    return texto("Método no permitido.", 405);
  } catch (e) {
    console.error(e);
    return texto("Error del servidor.", 500);
  }
});
