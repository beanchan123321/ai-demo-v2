import { ErrorCode, ErrorMessages } from './errorCode';

/**
 * 统一响应处理工具
 */
export class ResponseHandler {
  /**
   * 判断响应是否成功
   * @param {Object} response - 响应对象
   * @returns {Boolean}
   */
  static isSuccess(response) {
    return response && response.code === ErrorCode.SUCCESS;
  }

  /**
   * 获取响应数据
   * @param {Object} response - 响应对象
   * @returns {*}
   */
  static getData(response) {
    return response?.data;
  }

  /**
   * 获取错误消息
   * @param {Object} response - 响应对象
   * @returns {String}
   */
  static getErrorMessage(response) {
    if (!response) return '未知错误';
    return response.message || ErrorMessages[response.code] || '操作失败';
  }

  /**
   * 处理成功响应
   * @param {Object} response - 响应对象
   * @param {Function} onSuccess - 成功回调
   */
  static handleSuccess(response, onSuccess) {
    if (this.isSuccess(response)) {
      onSuccess?.(this.getData(response));
      return true;
    }
    return false;
  }

  /**
   * 处理错误响应
   * @param {Object} error - 错误对象
   * @param {Function} onError - 错误回调
   */
  static handleError(error, onError) {
    const message = this.getErrorMessage(error);
    onError?.(message, error);
    return message;
  }

  /**
   * 根据状态码执行不同操作
   * @param {Object} response - 响应对象
   * @param {Object} handlers - 处理器映射 { 200: fn, 401: fn, 500: fn }
   */
  static handleByCode(response, handlers) {
    const code = response?.code;
    const handler = handlers[code] || handlers.default;

    if (handler) {
      handler(response.data, response.message);
    }

    return code;
  }
}

export default ResponseHandler;
