// The files in public/ that the bot sends to Discord
export const filesFrom = (env) => {
  const file = async (name) => {
    const response = await env.ASSETS.fetch(`https://assets.local/${name}`);
    if (!response.ok) throw new Error(`${name} is missing`);
    return response;
  };
  return {
    fonts: async () => (await file('pdf/fonts.json')).json(),
    font: async (name) => new Uint8Array(await (await file(`pdf/${name}.font`)).arrayBuffer()),
    icons: async () => (await file('icons.json')).json(),
    banner: async () => {
      const bytes = new Uint8Array(await (await file('server-banner.jpg')).arrayBuffer());
      let binary = '';
      for (let i = 0; i < bytes.length; i += 8192) binary += String.fromCharCode(...bytes.subarray(i, i + 8192));
      return `data:image/jpeg;base64,${btoa(binary)}`;
    },
  };
};
