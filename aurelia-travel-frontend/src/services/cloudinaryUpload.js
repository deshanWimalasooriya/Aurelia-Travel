import axios from 'axios';
import api from './api';

/**
 * Uploads an image directly to Cloudinary using a short-lived signature from
 * the backend (hotel managers/admins only). The signature also pins
 * allowed_formats, so Cloudinary rejects anything but JPEG/PNG/WebP.
 * @param {File} file - The image file from an <input type="file">
 * @returns {Promise<string>} - The secure URL of the uploaded image
 */
export const uploadImageDirectly = async (file) => {
    try {
        // 1. Signature from our API (session cookie is sent by the shared instance)
        const { data } = await api.get('/upload/signature');
        const { signature, timestamp, folder, allowedFormats, cloudName, apiKey } = data;

        // 2. Exactly the signed parameters, plus the file
        const formData = new FormData();
        formData.append('file', file);
        formData.append('api_key', apiKey);
        formData.append('timestamp', timestamp);
        formData.append('signature', signature);
        formData.append('folder', folder);
        formData.append('allowed_formats', allowedFormats);

        // 3. Upload straight to Cloudinary (a third-party URL, so plain axios without our cookies)
        const cloudinaryUrl = `https://api.cloudinary.com/v1_1/${cloudName}/image/upload`;
        const uploadResponse = await axios.post(cloudinaryUrl, formData);

        return uploadResponse.data.secure_url;
    } catch (error) {
        console.error("Direct Upload Failed:", error);
        throw new Error("Failed to upload image to the cloud.");
    }
};
