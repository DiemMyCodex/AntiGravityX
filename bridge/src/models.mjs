import { execFile } from 'node:child_process';

/** @type {readonly string[]} */
export const EFFORT_LEVELS = Object.freeze(['low', 'medium', 'high', 'xhigh', 'max']);

const ANSI_PATTERN = /\x1b\[[0-9;?]*[ -/]*[@-~]/g;
const BRAILLE_SPINNER_PATTERN = /^[\u2800-\u28ff\s]+/;
const HEADER_LINE_PATTERN = /^(?:fetching|loading|available\s+models|model\s+id|model\s+name|id\s+label|[-=_]{3,})/i;
const VALID_MODEL_ID_PATTERN = /^[a-z0-9][a-z0-9._:/-]*$/i;

const EFFORT_PAREN_PATTERN = /\s*\((low|medium|high|xhigh|max)\)\s*/i;
const EFFORT_ID_SUFFIX_PATTERN = /-(low|medium|high|xhigh|max)$/i;

const BADGE_PATTERNS = [
  { regex: /\s*[\[(]\s*(leaving\s+soon)\s*[\])]\s*/i, label: 'Leaving Soon' },
  { regex: /\s*[\[(]\s*(new)\s*[\])]\s*/i, label: 'New' },
  { regex: /\s*[\[(]\s*(notice)\s*[\])]\s*/i, label: 'Notice' },
  { regex: /\s*[\[(]\s*(preview)\s*[\])]\s*/i, label: 'Preview' },
  { regex: /\s*[\[(]\s*(beta)\s*[\])]\s*/i, label: 'Beta' },
  { regex: /\s*[\[(]\s*(experimental)\s*[\])]\s*/i, label: 'Experimental' },
  { regex: /\s*[\[(]\s*(deprecated)\s*[\])]\s*/i, label: 'Deprecated' },
];

/**
 * @typedef {Object} ModelInfo
 * @property {string} id
 * @property {string} label
 * @property {string} family
 * @property {string | null} effort
 * @property {string | null} badge
 */

/**
 * Strip ANSI sequences and resolve carriage-return spinner overwrites on a single line.
 * @param {string} rawLine
 * @returns {string}
 */
function cleanLine(rawLine) {
  const noAnsi = String(rawLine ?? '').replace(ANSI_PATTERN, '');
  const segments = noAnsi.split('\r');
  for (let i = segments.length - 1; i >= 0; i -= 1) {
    const candidate = segments[i].trim();
    if (candidate.length > 0) {
      return candidate;
    }
  }
  return '';
}

/**
 * Extract effort level, status badge, and normalized family from a model id + label.
 * @param {string} id
 * @param {string} label
 * @returns {{ family: string, effort: string | null, badge: string | null }}
 */
function deriveModelMetadata(id, label) {
  let working = label.trim();
  let badge = null;

  for (const entry of BADGE_PATTERNS) {
    if (entry.regex.test(working)) {
      badge = entry.label;
      working = working.replace(entry.regex, ' ').trim();
      break;
    }
  }

  let effort = null;
  const labelEffortMatch = working.match(EFFORT_PAREN_PATTERN);
  if (labelEffortMatch) {
    effort = labelEffortMatch[1].toLowerCase();
    working = working.replace(EFFORT_PAREN_PATTERN, ' ').trim();
  } else {
    const idEffortMatch = id.match(EFFORT_ID_SUFFIX_PATTERN);
    if (idEffortMatch) {
      effort = idEffortMatch[1].toLowerCase();
    }
  }

  const family = working.replace(/\s{2,}/g, ' ').trim() || label.trim() || id;
  return { family, effort, badge };
}

/**
 * Parse a single line from `agy models` into a ModelInfo object, or null if non-model line.
 * Supports tab-delimited (`<id>\t<label>`) and column-spaced (`<id>   <label>`) formats.
 * @param {string} rawLine
 * @returns {ModelInfo | null}
 */
export function parseModelLine(rawLine) {
  const line = cleanLine(rawLine);
  if (!line) return null;

  const withoutSpinner = line.replace(BRAILLE_SPINNER_PATTERN, '').trim();
  if (!withoutSpinner || HEADER_LINE_PATTERN.test(withoutSpinner)) {
    return null;
  }

  let id = '';
  let label = '';

  const tabIdx = line.indexOf('\t');
  if (tabIdx > 0) {
    id = line.slice(0, tabIdx).trim();
    label = line.slice(tabIdx + 1).trim();
  } else {
    const spacedMatch = line.match(/^(\S+)\s{2,}(.+)$/);
    if (!spacedMatch) {
      return null;
    }
    id = spacedMatch[1].trim();
    label = spacedMatch[2].trim();
  }

  if (!id || !label || !VALID_MODEL_ID_PATTERN.test(id)) {
    return null;
  }

  if (HEADER_LINE_PATTERN.test(id) || HEADER_LINE_PATTERN.test(label)) {
    return null;
  }

  const { family, effort, badge } = deriveModelMetadata(id, label);
  return { id, label, family, effort, badge };
}

/**
 * Parse raw stdout/stderr output from `agy models` into deduplicated ModelInfo objects.
 * @param {string} rawOutput
 * @returns {ModelInfo[]}
 */
export function parseModelsOutput(rawOutput) {
  if (typeof rawOutput !== 'string' || rawOutput.length === 0) {
    return [];
  }

  const lines = rawOutput.split('\n');
  const seen = new Set();
  /** @type {ModelInfo[]} */
  const models = [];

  for (const rawLine of lines) {
    const parsed = parseModelLine(rawLine);
    if (!parsed || seen.has(parsed.id)) {
      continue;
    }
    seen.add(parsed.id);
    models.push(parsed);
  }

  return models;
}

/**
 * Group flat ModelInfo entries by family while preserving discovery order.
 * @param {ModelInfo[]} models
 * @returns {Array<{ family: string, badge: string | null, efforts: string[], models: ModelInfo[] }>}
 */
export function groupModelsByFamily(models) {
  /** @type {Map<string, { family: string, badge: string | null, efforts: string[], models: ModelInfo[] }>} */
  const groups = new Map();

  for (const model of models) {
    let group = groups.get(model.family);
    if (!group) {
      group = {
        family: model.family,
        badge: model.badge ?? null,
        efforts: [],
        models: [],
      };
      groups.set(model.family, group);
    }
    if (!group.badge && model.badge) {
      group.badge = model.badge;
    }
    if (model.effort && !group.efforts.includes(model.effort)) {
      group.efforts.push(model.effort);
    }
    group.models.push(model);
  }

  return Array.from(groups.values());
}

/**
 * Run live `agy models` command and parse available models dynamically.
 * Never returns a hardcoded fallback list.
 * @param {Object} [options]
 * @param {string} [options.command]
 * @param {string[]} [options.args]
 * @param {number} [options.timeoutMs]
 * @param {NodeJS.ProcessEnv} [options.env]
 * @param {typeof execFile} [options.execFileImpl]
 * @returns {Promise<ModelInfo[]>}
 */
export function fetchLiveModels(options = {}) {
  const {
    command = process.env.AGY_BIN || 'agy',
    args = ['models'],
    timeoutMs = 30_000,
    env = process.env,
    execFileImpl = execFile,
  } = options;

  return new Promise((resolve, reject) => {
    execFileImpl(
      command,
      args,
      {
        encoding: 'utf8',
        timeout: timeoutMs,
        maxBuffer: 1024 * 1024,
        env,
      },
      (err, stdout, stderr) => {
        if (err) {
          const detail = typeof stderr === 'string' && stderr.trim()
            ? `: ${stderr.trim().slice(0, 200)}`
            : '';
          const wrapped = new Error(`Failed to fetch models from "${command} ${args.join(' ')}"${detail}`);
          wrapped.cause = err;
          reject(wrapped);
          return;
        }
        resolve(parseModelsOutput(stdout || ''));
      },
    );
  });
}
