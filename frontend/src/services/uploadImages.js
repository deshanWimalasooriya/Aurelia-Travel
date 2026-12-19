import api from './api';

/**
 * Uploads images through the backend, which checks the file content and picks the storage path.
 * Files go one request each (the API limit is 5 MB per file) and the URLs keep the input order.
 *
 * @param {File[]} files
 * @param {'avatars'|'hotels'|'rooms'} folder
 * @returns {Promise<string[]>}
 */
export async function uploadImages(files, folder) {
  const urls = [];
  for (const file of files) {
    const body = new FormData();
    body.append('file', file);
    body.append('folder', folder);
    const res = await api.post('/upload', body, { headers: { 'Content-Type': 'multipart/form-data' } });
    if (!res.data?.url) throw new Error('Upload failed');
    urls.push(res.data.url);
  }
  return urls;
}

/** The server's reason when it gave one ("Image exceeds maximum allowed size…"), else the fallback. */
export const errorMessage = (err, fallback) => err?.response?.data?.message || fallback;
