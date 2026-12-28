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
    video: async (name) => new Uint8Array(await (await file(name)).arrayBuffer()),
    icons: async () => (await file('icons.json')).json(),
    picture: async (name) => {
      const bytes = new Uint8Array(await (await file(name)).arrayBuffer());
      let binary = '';
      for (let i = 0; i < bytes.length; i += 8192) binary += String.fromCharCode(...bytes.subarray(i, i + 8192));
      return `data:image/${name.split('.').pop().replace('jpg', 'jpeg')};base64,${btoa(binary)}`;
    },
  };
};
