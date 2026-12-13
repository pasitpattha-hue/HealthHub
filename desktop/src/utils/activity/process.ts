import type { ActivityParseResult, ActivitySessionMeta, ChartPoint, CurveSummary, ParseErrorCode } from '../../types/health';
import { buildCurveSummary, CURVE_CONSTANTS, downsampleForChart } from '../curveEngine';
import { parseActivityFile } from './index';
import type { ParseActivityOptions } from './index';

export type ProcessedActivity =
  | { ok: true; meta: ActivitySessionMeta; warnings: string[]; summary: CurveSummary; chart: ChartPoint[] }
  | { ok: false; error: ParseErrorCode; messageTh: string };

/** Pure pipeline shared by the UI and the (FIT-only) Web Worker: parse -> summary -> chart points. */
export async function processActivityFile(
  bytes: Uint8Array,
  fileName: string,
  opts: ParseActivityOptions = {},
  maxPoints: number = CURVE_CONSTANTS.CHART_MAX_POINTS_DESKTOP,
): Promise<ProcessedActivity> {
  const r: ActivityParseResult = await parseActivityFile(bytes, fileName, opts);
  if (!r.ok) return r;
  return {
    ok: true,
    meta: r.session.meta,
    warnings: [...r.session.warnings],
    summary: buildCurveSummary(r.session),
    chart: downsampleForChart(r.session, maxPoints),
  };
}
