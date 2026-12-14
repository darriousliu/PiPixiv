import { getAltStoreSource } from "@/lib/altstore";

/** 为 SideStore / LiveContainer / AltStore 提供动态刷新的软件源 JSON。 */
export async function GET() {
  const source = await getAltStoreSource();
  if (!source) {
    return Response.json(
      { error: "Unable to load release metadata from GitHub." },
      {
        status: 503,
        headers: {
          "Cache-Control": "no-store",
        },
      },
    );
  }

  return Response.json(source, {
    headers: {
      "Cache-Control": "public, max-age=300, s-maxage=900, stale-while-revalidate=86400",
      "Access-Control-Allow-Origin": "*",
    },
  });
}
