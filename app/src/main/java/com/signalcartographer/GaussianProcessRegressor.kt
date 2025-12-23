package com.signalcartographer

import kotlin.math.exp
import kotlin.math.pow

/**
 * Gaussian Process Regressor с RBF (Radial Basis Function) kernel
 */
class GaussianProcessRegressor(
    private val lengthScale: Double = 50.0,
    val signalVariance: Double = 1.0,
    private val noiseVariance: Double = 0.1
) {
    
    private var XTrain: Array<DoubleArray>? = null
    private var yTrain: DoubleArray? = null
    private var KInv: Array<DoubleArray>? = null
    
    /**
     * Обучение модели на данных
     * @param X Матрица признаков [n_samples x 2] (координаты x, y)
     * @param y Вектор целевых значений [n_samples] (RSSI значения)
     */
    fun fit(X: Array<DoubleArray>, y: DoubleArray) {
        require(X.isNotEmpty() && X[0].size == 2) { "X must be [n_samples x 2]" }
        require(X.size == y.size) { "X and y must have same number of samples" }
        
        XTrain = X
        yTrain = y
        
        val n = X.size
        
        val K = computeKernelMatrix(X, X)
        
        // Добавляем шум к диагонали: K = K + noise_variance * I
        for (i in 0 until n) {
            K[i][i] += noiseVariance
        }
        
        KInv = MatrixUtils.invert(K)
    }
    
    /**
     * Предсказание для новых точек
     * @param XTest Матрица тестовых точек [n_test x 2]
     * @return Предсказанные значения [n_test]
     */
    fun predict(XTest: Array<DoubleArray>): DoubleArray {
        val X = XTrain ?: throw IllegalStateException("Model must be fitted before prediction")
        val y = yTrain ?: throw IllegalStateException("Model must be fitted before prediction")
        val KInv = KInv ?: throw IllegalStateException("Model must be fitted before prediction")
        
        val nTest = XTest.size
        
        // K* - ковариация между обучающими и тестовыми точками
        val KStar = computeKernelMatrix(X, XTest)
        
        // K** - ковариация между тестовыми точками
        val KStarStar = computeKernelMatrix(XTest, XTest)
        
        val KStarT = Array(KStar[0].size) { i ->
            DoubleArray(KStar.size) { j ->
                KStar[j][i]
            }
        }
        
        // Предсказание: mean = K*^T * K^-1 * y
        val KStarT_KInv = MatrixUtils.multiply(KStarT, KInv)
        val mean = DoubleArray(nTest) { i ->
            var sum = 0.0
            for (j in 0 until y.size) {
                sum += KStarT_KInv[i][j] * y[j]
            }
            sum
        }
        
        return mean
    }
    
    /**
     * Предсказание для новых точек с оценкой неопределенности (дисперсии)
     */
    fun predictWithVariance(XTest: Array<DoubleArray>): Pair<DoubleArray, DoubleArray> {
        val X = XTrain ?: return doubleArrayOf() to doubleArrayOf()
        val y = yTrain ?: return doubleArrayOf() to doubleArrayOf()
        val KInv = KInv ?: return doubleArrayOf() to doubleArrayOf()
        
        val nTest = XTest.size
        val KStar = computeKernelMatrix(X, XTest)
        val KStarT = transpose(KStar)
        
        // Mean = K*^T * K^-1 * y
        val KStarT_KInv = MatrixUtils.multiply(KStarT, KInv)
        val mean = DoubleArray(nTest) { i ->
            var sum = 0.0
            for (j in 0 until y.size) sum += KStarT_KInv[i][j] * y[j]
            sum
        }
        
        // Variance = K** - K*^T * K^-1 * K*
        // Для оптимизации считаем только диагональ (неопределенность в конкретной точке)
        val variance = DoubleArray(nTest) { i ->
            val kStarStar = signalVariance 
            var reduction = 0.0
            for (j in 0 until X.size) {
                reduction += KStarT_KInv[i][j] * KStar[j][i]
            }
            (kStarStar - reduction).coerceAtLeast(0.0)
        }
        
        return mean to variance
    }

    private fun transpose(matrix: Array<DoubleArray>): Array<DoubleArray> {
        val m = matrix.size
        val n = matrix[0].size
        val result = Array(n) { DoubleArray(m) }
        for (i in 0 until m) {
            for (j in 0 until n) {
                result[j][i] = matrix[i][j]
            }
        }
        return result
    }

    /**
     * RBF (Radial Basis Function) kernel
     * K(x1, x2) = signal_variance * exp(-0.5 * ||x1 - x2||^2 / length_scale^2)
     */
    private fun rbfKernel(x1: DoubleArray, x2: DoubleArray): Double {
        val diff = DoubleArray(x1.size) { i -> x1[i] - x2[i] }
        val squaredDistance = diff.sumOf { it * it }
        return signalVariance * exp(-0.5 * squaredDistance / (lengthScale * lengthScale))
    }
    
    /**
     * Вычисление ковариационной матрицы между двумя наборами точек
     */
    private fun computeKernelMatrix(X1: Array<DoubleArray>, X2: Array<DoubleArray>): Array<DoubleArray> {
        val n1 = X1.size
        val n2 = X2.size
        
        return Array(n1) { i ->
            DoubleArray(n2) { j ->
                rbfKernel(X1[i], X2[j])
            }
        }
    }
}

