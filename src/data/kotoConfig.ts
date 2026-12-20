export type MascotStateId =
  | 'idle'
  | 'blink'
  | 'ear_wiggle'
  | 'head_tilt'
  | 'sleep'
  | 'wake'
  | 'yawn'
  | 'joy'
  | 'surprise'
  | 'curious'
  | 'confused'
  | 'sad'
  | 'thinking'
  | 'stretch'
  | 'walk'
  | 'tap'
  | 'gaze'
  | 'purr';

export interface MascotStateMeta {
  id: MascotStateId;
  label: string;
  pose: 'front' | 'three_quarter' | 'three_quarter_left' | 'side_right' | 'side_left';
}

export const MASCOT_STATES: MascotStateMeta[] = [
  { id: 'idle', label: 'Отдыхает', pose: 'front' },
  { id: 'blink', label: 'Моргает', pose: 'front' },
  { id: 'ear_wiggle', label: 'Работает над задачей', pose: 'three_quarter' },
  { id: 'head_tilt', label: 'Слушает', pose: 'front' },
  { id: 'sleep', label: 'Спит', pose: 'side_right' },
  { id: 'wake', label: 'Просыпается', pose: 'front' },
  { id: 'yawn', label: 'Зевает', pose: 'front' },
  { id: 'joy', label: 'Радуется', pose: 'front' },
  { id: 'surprise', label: 'Удивлён', pose: 'front' },
  { id: 'curious', label: 'Любопытство', pose: 'three_quarter' },
  { id: 'confused', label: 'Замешательство', pose: 'three_quarter_left' },
  { id: 'sad', label: 'Расстроен', pose: 'side_left' },
  { id: 'thinking', label: 'Думает', pose: 'three_quarter' },
  { id: 'stretch', label: 'Потягивается', pose: 'front' },
  { id: 'walk', label: 'Гуляет по экрану', pose: 'side_right' },
  { id: 'tap', label: 'Откликается', pose: 'front' },
  { id: 'gaze', label: 'Смотрит за вами', pose: 'front' },
  { id: 'purr', label: 'Мурлычет', pose: 'front' },
];

export const KOTO_SPRITES = {
  front: '/koto/koto_front.png',
  three_quarter: '/koto/koto_three_quarter.png',
  three_quarter_left: '/koto/koto_three_quarter_left.png',
  side_right: '/koto/koto_side_right.png',
  side_left: '/koto/koto_side_left.png',
  side_profile: '/koto/koto_side_profile.png',
  back: '/koto/koto_back.png',
  back_three_quarter: '/koto/koto_back_three_quarter.png',
};

export const TURNAROUND_GALLERY = [
  { label: 'Фронтальный вид', src: KOTO_SPRITES.front, file: 'drawable-nodpi/koto_front.png' },
  { label: 'Ракурс 3/4', src: KOTO_SPRITES.three_quarter, file: 'drawable-nodpi/koto_three_quarter.png' },
  { label: 'Профиль справа', src: KOTO_SPRITES.side_right, file: 'drawable-nodpi/koto_side_right.png' },
  { label: 'Вид сзади', src: KOTO_SPRITES.back, file: 'drawable-nodpi/koto_back.png' },
  { label: 'Сзади 3/4', src: KOTO_SPRITES.back_three_quarter, file: 'drawable-nodpi/koto_back_three_quarter.png' },
  { label: 'Профиль с хвостом', src: KOTO_SPRITES.side_profile, file: 'drawable-nodpi/koto_side_profile.png' },
];

export interface AiProviderSpec {
  id: string;
  shortCode: string;
  name: string;
  baseUrl: string;
  customBaseUrl: boolean;
  defaultModel: string;
  apiFormat: 'OpenAI-совместимый' | 'Google Gemini' | 'Anthropic Messages';
  docsUrl: string;
}

export const AI_PROVIDERS: AiProviderSpec[] = [
  {
    id: 'openai',
    shortCode: 'OA',
    name: 'OpenAI',
    baseUrl: 'https://api.openai.com/v1',
    customBaseUrl: true,
    defaultModel: 'gpt-4o-mini',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://platform.openai.com/docs/api-reference',
  },
  {
    id: 'gemini',
    shortCode: 'GM',
    name: 'Google Gemini',
    baseUrl: 'https://generativelanguage.googleapis.com/v1beta',
    customBaseUrl: false,
    defaultModel: 'gemini-2.5-flash',
    apiFormat: 'Google Gemini',
    docsUrl: 'https://ai.google.dev/gemini-api/docs',
  },
  {
    id: 'anthropic',
    shortCode: 'CL',
    name: 'Anthropic Claude',
    baseUrl: 'https://api.anthropic.com/v1',
    customBaseUrl: false,
    defaultModel: 'claude-3-5-sonnet-20241022',
    apiFormat: 'Anthropic Messages',
    docsUrl: 'https://docs.anthropic.com/en/api/messages',
  },
  {
    id: 'deepseek',
    shortCode: 'DS',
    name: 'DeepSeek',
    baseUrl: 'https://api.deepseek.com',
    customBaseUrl: true,
    defaultModel: 'deepseek-chat',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://api-docs.deepseek.com/',
  },
  {
    id: 'mistral',
    shortCode: 'MS',
    name: 'Mistral AI',
    baseUrl: 'https://api.mistral.ai/v1',
    customBaseUrl: true,
    defaultModel: 'mistral-small-latest',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://docs.mistral.ai/api/',
  },
  {
    id: 'groq',
    shortCode: 'GQ',
    name: 'Groq',
    baseUrl: 'https://api.groq.com/openai/v1',
    customBaseUrl: true,
    defaultModel: 'llama-3.3-70b-versatile',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://console.groq.com/docs/api-reference',
  },
  {
    id: 'openrouter',
    shortCode: 'OR',
    name: 'OpenRouter',
    baseUrl: 'https://openrouter.ai/api/v1',
    customBaseUrl: true,
    defaultModel: 'openrouter/auto',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://openrouter.ai/docs/api-reference/overview',
  },
  {
    id: 'xai',
    shortCode: 'XA',
    name: 'xAI',
    baseUrl: 'https://api.x.ai/v1',
    customBaseUrl: true,
    defaultModel: 'grok-2-latest',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://docs.x.ai/api',
  },
  {
    id: 'qwen',
    shortCode: 'QW',
    name: 'Qwen (DashScope)',
    baseUrl: 'https://dashscope-intl.aliyuncs.com/compatible-mode/v1',
    customBaseUrl: true,
    defaultModel: 'qwen-plus',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://www.alibabacloud.com/help/en/model-studio/compatibility-of-openai-with-dashscope',
  },
  {
    id: 'custom',
    shortCode: 'API',
    name: 'Пользовательский API',
    baseUrl: 'http://10.0.2.2:11434/v1',
    customBaseUrl: true,
    defaultModel: 'custom-model',
    apiFormat: 'OpenAI-совместимый',
    docsUrl: 'https://platform.openai.com/docs/api-reference/chat',
  },
];
