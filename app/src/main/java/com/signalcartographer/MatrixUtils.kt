package com.signalcartographer

import kotlin.math.sqrt

/**
 * Утилиты для работы с матрицами
 * Реализует операции перемножения и инверсии матриц
 */
object MatrixUtils {
    
    /**
     * Перемножение двух матриц
     * @param a Первая матрица [m x n]
     * @param b Вторая матрица [n x p]
     * @return Результат [m x p]
     */
    fun multiply(a: Array<DoubleArray>, b: Array<DoubleArray>): Array<DoubleArray> {
        val m = a.size
        val n = a[0].size
        val p = b[0].size
        
        require(n == b.size) { "Matrix dimensions incompatible for multiplication" }
        
        val result = Array(m) { DoubleArray(p) }
        
        for (i in 0 until m) {
            for (j in 0 until p) {
                var sum = 0.0
                for (k in 0 until n) {
                    sum += a[i][k] * b[k][j]
                }
                result[i][j] = sum
            }
        }
        
        return result
    }
    
    /**
     * Инверсия матрицы методом Гаусса-Жордана
     * @param matrix Квадратная матрица [n x n]
     * @return Инвертированная матрица [n x n]
     */
    fun invert(matrix: Array<DoubleArray>): Array<DoubleArray> {
        val n = matrix.size
        require(n == matrix[0].size) { "Matrix must be square for inversion" }
        
        // Создаем расширенную матрицу [A | I]
        val augmented = Array(n) { i ->
            DoubleArray(2 * n) { j ->
                when {
                    j < n -> matrix[i][j]
                    j == n + i -> 1.0
                    else -> 0.0
                }
            }
        }
        
        // Прямой ход метода Гаусса
        for (i in 0 until n) {
            // Поиск максимального элемента в столбце (pivoting)
            var maxRow = i
            for (k in i + 1 until n) {
                if (kotlin.math.abs(augmented[k][i]) > kotlin.math.abs(augmented[maxRow][i])) {
                    maxRow = k
                }
            }
            
            // Перестановка строк
            val temp = augmented[i]
            augmented[i] = augmented[maxRow]
            augmented[maxRow] = temp
            
            // Проверка на вырожденность
            if (kotlin.math.abs(augmented[i][i]) < 1e-10) {
                throw IllegalArgumentException("Matrix is singular and cannot be inverted")
            }
            
            // Нормализация ведущей строки
            val pivot = augmented[i][i]
            for (j in 0 until 2 * n) {
                augmented[i][j] /= pivot
            }
            
            // Исключение элементов ниже диагонали
            for (k in 0 until n) {
                if (k != i) {
                    val factor = augmented[k][i]
                    for (j in 0 until 2 * n) {
                        augmented[k][j] -= factor * augmented[i][j]
                    }
                }
            }
        }
        
        // Извлечение обратной матрицы
        return Array(n) { i ->
            DoubleArray(n) { j ->
                augmented[i][n + j]
            }
        }
    }
    
    /**
     * Сложение двух матриц
     */
    fun add(a: Array<DoubleArray>, b: Array<DoubleArray>): Array<DoubleArray> {
        val m = a.size
        val n = a[0].size
        require(m == b.size && n == b[0].size) { "Matrix dimensions must match" }
        
        return Array(m) { i ->
            DoubleArray(n) { j ->
                a[i][j] + b[i][j]
            }
        }
    }
    
    /**
     * Умножение матрицы на скаляр
     */
    fun scale(matrix: Array<DoubleArray>, scalar: Double): Array<DoubleArray> {
        return Array(matrix.size) { i ->
            DoubleArray(matrix[i].size) { j ->
                matrix[i][j] * scalar
            }
        }
    }
    
    /**
     * Создание единичной матрицы
     */
    fun identity(size: Int): Array<DoubleArray> {
        return Array(size) { i ->
            DoubleArray(size) { j ->
                if (i == j) 1.0 else 0.0
            }
        }
    }
}

