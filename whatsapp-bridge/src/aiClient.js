/**
 * Zero-Hardcoded-Model AI Client for WhatsApp Auto-Reply.
 * Uses the user's own free Groq, Gemini, or OpenRouter API key and live-fetched model ID.
 * Includes live model listing and 1-retry 404 auto-heal.
 */

const NON_CHAT_KEYWORDS = [
  'whisper',
  'tts',
  'embed',
  'embedding',
  'moderation',
  'guard',
  'rerank',
  'imagen',
  'veo',
  'audio',
  'speech',
  'vision-only',
  'dall-e',
  'flux'
];

function isChatModelId(id) {
  const lower = String(id || '').toLowerCase();
  if (!lower) return false;
  return !NON_CHAT_KEYWORDS.some((kw) => lower.includes(kw));
}

export async function fetchLiveModels(provider, apiKey) {
  const p = String(provider || '').toLowerCase();
  if (!apiKey || !String(apiKey).trim()) {
    throw new Error(`API key is required to fetch live models for ${provider}`);
  }
  const key = String(apiKey).trim();

  if (p === 'groq') {
    const res = await fetch('https://api.groq.com/openai/v1/models', {
      headers: { Authorization: `Bearer ${key}` }
    });
    if (!res.ok) throw new Error(`Groq models HTTP ${res.status}: ${await res.text()}`);
    const json = await res.json();
    return (json.data || [])
      .filter((m) => m.active !== false && isChatModelId(m.id))
      .map((m) => m.id)
      .sort();
  }

  if (p === 'openrouter') {
    const res = await fetch('https://openrouter.ai/api/v1/models', {
      headers: { Authorization: `Bearer ${key}` }
    });
    if (!res.ok) throw new Error(`OpenRouter models HTTP ${res.status}: ${await res.text()}`);
    const json = await res.json();
    return (json.data || [])
      .filter((m) => isChatModelId(m.id))
      .map((m) => m.id)
      .sort();
  }

  if (p === 'gemini') {
    const res = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models?key=${encodeURIComponent(key)}`
    );
    if (!res.ok) throw new Error(`Gemini models HTTP ${res.status}: ${await res.text()}`);
    const json = await res.json();
    return (json.models || [])
      .filter(
        (m) =>
          Array.isArray(m.supportedGenerationMethods) &&
          m.supportedGenerationMethods.includes('generateContent') &&
          isChatModelId(m.name)
      )
      .map((m) => String(m.name).replace(/^models\//, ''))
      .sort();
  }

  throw new Error(`Unsupported AI provider: ${provider}. Use groq, gemini, or openrouter.`);
}

export function buildSystemPrompt(persona = {}, contactMemory = null) {
  const lines = [
    persona.systemPrompt?.trim() ||
      'You are a helpful, concise WhatsApp assistant replying naturally on behalf of the account owner.',
    persona.tone ? `Tone: ${persona.tone}.` : '',
    persona.language ? `Preferred reply language: ${persona.language}.` : '',
    'Keep replies concise and natural for WhatsApp chat. Do not invent facts or promises.'
  ].filter(Boolean);

  if (contactMemory) {
    const pinned = (contactMemory.pinnedNotes || []).filter(Boolean);
    const facts = (contactMemory.facts || []).filter(Boolean).slice(-12);
    if (contactMemory.name) {
      lines.push(`Contact name: ${contactMemory.name}`);
    }
    if (pinned.length > 0) {
      lines.push(`Pinned notes about this contact:\n- ${pinned.join('\n- ')}`);
    }
    if (facts.length > 0) {
      lines.push(`Remembered facts about this contact:\n- ${facts.join('\n- ')}`);
    }
  }

  return lines.join('\n\n');
}

async function callProviderOnce({ provider, apiKey, model, systemPrompt, history, userMessage }) {
  const p = String(provider || '').toLowerCase();
  const key = String(apiKey || '').trim();
  const modelId = String(model || '').trim();

  if (!key) throw new Error('AI API key is missing');
  if (!modelId) throw new Error('MODEL_NOT_SELECTED');

  if (p === 'groq' || p === 'openrouter') {
    const endpoint =
      p === 'groq'
        ? 'https://api.groq.com/openai/v1/chat/completions'
        : 'https://openrouter.ai/api/v1/chat/completions';

    const messages = [{ role: 'system', content: systemPrompt }];
    for (const turn of history || []) {
      messages.push({
        role: turn.role === 'assistant' ? 'assistant' : 'user',
        content: String(turn.text || '')
      });
    }
    messages.push({ role: 'user', content: String(userMessage || '') });

    const headers = {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${key}`
    };
    if (p === 'openrouter') {
      headers['HTTP-Referer'] = 'https://venomai.app';
      headers['X-Title'] = 'Venom AI WhatsApp Automation';
    }

    const res = await fetch(endpoint, {
      method: 'POST',
      headers,
      body: JSON.stringify({
        model: modelId,
        messages,
        temperature: 0.6,
        max_tokens: 400
      })
    });

    if (!res.ok) {
      const errText = await res.text();
      const err = new Error(`${provider} HTTP ${res.status}: ${errText}`);
      err.status = res.status;
      throw err;
    }

    const json = await res.json();
    const reply = json?.choices?.[0]?.message?.content?.trim();
    if (!reply) throw new Error(`${provider} returned empty reply`);
    return { reply, usedModel: modelId };
  }

  if (p === 'gemini') {
    const contents = [];
    for (const turn of history || []) {
      contents.push({
        role: turn.role === 'assistant' ? 'model' : 'user',
        parts: [{ text: String(turn.text || '') }]
      });
    }
    contents.push({ role: 'user', parts: [{ text: String(userMessage || '') }] });

    const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
      modelId
    )}:generateContent?key=${encodeURIComponent(key)}`;

    const res = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: systemPrompt }] },
        contents,
        generationConfig: { temperature: 0.6, maxOutputTokens: 400 }
      })
    });

    if (!res.ok) {
      const errText = await res.text();
      const err = new Error(`Gemini HTTP ${res.status}: ${errText}`);
      err.status = res.status;
      throw err;
    }

    const json = await res.json();
    const reply = json?.candidates?.[0]?.content?.parts
      ?.map((part) => part.text || '')
      .join('')
      .trim();
    if (!reply) throw new Error('Gemini returned empty reply');
    return { reply, usedModel: modelId };
  }

  throw new Error(`Unsupported AI provider: ${provider}`);
}

/**
 * Generates an AI reply with automatic 1-retry 404/blank-model auto-heal
 * by querying the provider's live model catalog.
 */
export async function generateAiReply({
  aiConfig,
  persona,
  contactMemory,
  userMessage,
  onModelHealed
}) {
  const provider = aiConfig?.provider;
  const apiKey = aiConfig?.apiKey;
  let model = aiConfig?.model;

  if (!provider || !apiKey) {
    throw new Error('AI provider or API key not configured for this WhatsApp account');
  }

  const systemPrompt = buildSystemPrompt(persona, contactMemory);
  const history = (contactMemory?.recentMessages || []).slice(-8);

  try {
    if (!model || !String(model).trim()) {
      const liveModels = await fetchLiveModels(provider, apiKey);
      if (liveModels.length === 0) throw new Error(`No live chat models available for ${provider}`);
      model = liveModels[0];
      if (onModelHealed) await onModelHealed(model);
    }

    return await callProviderOnce({
      provider,
      apiKey,
      model,
      systemPrompt,
      history,
      userMessage
    });
  } catch (err) {
    if (err.status === 404 || err.message === 'MODEL_NOT_SELECTED') {
      const liveModels = await fetchLiveModels(provider, apiKey);
      const fallback = liveModels.find((m) => m !== model) || liveModels[0];
      if (!fallback) throw err;
      if (onModelHealed) await onModelHealed(fallback);
      return await callProviderOnce({
        provider,
        apiKey,
        model: fallback,
        systemPrompt,
        history,
        userMessage
      });
    }
    throw err;
  }
}

/**
 * Lightweight local fact extractor (zero extra API cost) to auto-learn
 * obvious contact details (name, email, order/budget hints) into MongoDB memory.
 */
export function extractQuickMemoryFacts(messageText) {
  const text = String(messageText || '').trim();
  if (!text) return [];
  const facts = [];

  const nameMatch = /\b(?:my name is|i am|i'm|mera naam)\s+([A-Za-z][A-Za-z\s]{1,28})/i.exec(text);
  if (nameMatch) {
    const candidate = nameMatch[1].trim().replace(/[.,!?]+$/, '');
    if (candidate.length >= 2) facts.push(`Name mentioned: ${candidate}`);
  }

  const emailMatch = /\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b/i.exec(text);
  if (emailMatch) {
    facts.push(`Email: ${emailMatch[0]}`);
  }

  const budgetMatch = /\b(?:budget|price|order)\s*(?:is|hai|:)?\s*(?:₹|rs\.?|inr|\$)?\s*(\d[\d,]*)/i.exec(text);
  if (budgetMatch) {
    facts.push(`Mentioned amount/order detail: ${budgetMatch[0].trim()}`);
  }

  return facts;
}
