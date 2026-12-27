import mojangKeys from "./mojang-keys.json";
import { serve } from "./players.js";
import { social } from "./social.js";

export { Players } from "./players.js";
export const Social = social(mojangKeys);
export default serve(mojangKeys);
